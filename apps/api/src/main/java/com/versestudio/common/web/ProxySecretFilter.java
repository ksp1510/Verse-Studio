package com.versestudio.common.web;

import com.versestudio.common.api.ApiError;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * For hosting where the API has a public address (the web app on Vercel, the API on Render's
 * free tier): only requests forwarded by the web app are served. The web app adds a shared
 * secret and the visitor's address; the secret is checked here, and the address then becomes
 * the request's remote address, so sign-in throttling counts each visitor, not the web app.
 *
 * <p>With no secret configured (local development, a private network) this filter does nothing.
 * Health checks are always allowed, so the host can probe the API.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ProxySecretFilter extends OncePerRequestFilter {

    /** Must match apps/web/src/proxy.ts. */
    public static final String SECRET_HEADER = "X-Verse-Proxy-Secret";
    public static final String CLIENT_IP_HEADER = "X-Verse-Client-Ip";

    /** An IPv4 or IPv6 literal; never resolved, only used as a key. */
    private static final Pattern IP_LITERAL = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");

    private final byte[] secret;
    private final ObjectMapper objectMapper;

    public ProxySecretFilter(@Value("${verse.proxy.secret:}") String secret, ObjectMapper objectMapper) {
        this.secret = secret.isBlank() ? null : secret.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return secret == null || request.getRequestURI().startsWith("/actuator/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String presented = request.getHeader(SECRET_HEADER);
        if (presented == null || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            ApiError error = new ApiError(ErrorCode.FORBIDDEN.name(), "You don't have access to this.", List.of(), RequestIds.current());
            response.setStatus(ErrorCode.FORBIDDEN.status().value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(), ApiResponse.failure(error));
            return;
        }
        String clientIp = request.getHeader(CLIENT_IP_HEADER);
        if (clientIp == null || !IP_LITERAL.matcher(clientIp).matches()) {
            chain.doFilter(request, response);
            return;
        }
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override
            public String getRemoteAddr() {
                return clientIp;
            }

            @Override
            public String getRemoteHost() {
                return clientIp;
            }
        }, response);
    }
}
