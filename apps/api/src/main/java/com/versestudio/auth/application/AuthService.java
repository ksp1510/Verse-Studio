package com.versestudio.auth.application;

import com.versestudio.auth.domain.EmailAddresses;
import com.versestudio.auth.infrastructure.UserAccountRepository;
import com.versestudio.common.audit.AuditLogService;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.config.VerseSecurityProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();
    private final LoginAttemptLimiter limiter;
    private final UserAccountRepository users;
    private final AuditLogService audit;
    private final VerseSecurityProperties properties;
    private final Clock clock;

    public AuthService(AuthenticationManager authenticationManager,
                       SessionAuthenticationStrategy sessionAuthenticationStrategy,
                       SecurityContextRepository securityContextRepository,
                       LoginAttemptLimiter limiter,
                       UserAccountRepository users,
                       AuditLogService audit,
                       VerseSecurityProperties properties,
                       Clock clock) {
        this.authenticationManager = authenticationManager;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.securityContextRepository = securityContextRepository;
        this.limiter = limiter;
        this.users = users;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Verifies the credentials and starts an authenticated session: the session ID
     * and CSRF token are rotated, and the security context is stored in the session.
     */
    public CurrentUser login(String email, String password, HttpServletRequest request, HttpServletResponse response) {
        String clientKey = request.getRemoteAddr();
        limiter.lockedFor(clientKey).ifPresent(remaining -> {
            audit.record(null, "auth.login.blocked", "session", null, Map.of("client", clientKey));
            throw new TooManyLoginAttemptsException(remaining);
        });

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(EmailAddresses.normalize(email), password));
        } catch (AuthenticationException ex) {
            limiter.recordFailure(clientKey);
            audit.record(null, "auth.login.failed", "session", null, Map.of("client", clientKey));
            throw new InvalidCredentialsException();
        }
        limiter.reset(clientKey);

        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        contextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        request.getSession().setMaxInactiveInterval((int) properties.sessionIdleTimeout().toSeconds());
        issueFreshCsrfToken(request);

        VerseUserPrincipal principal = (VerseUserPrincipal) authentication.getPrincipal();
        users.updateLastLoginAt(principal.id(), Instant.now(clock));
        audit.record(principal.id(), "auth.login.succeeded", "session", null, Map.of("client", clientKey));
        return CurrentUser.from(principal);
    }

    public CurrentUser currentUser(VerseUserPrincipal principal) {
        return users.findById(principal.id())
                .map(user -> new CurrentUser(user.getId(), user.getEmail(), user.getDisplayName()))
                .orElseThrow(() -> new ResourceNotFoundException("Account"));
    }

    /** Loads the deferred token rotated above so the new XSRF-TOKEN cookie is in this response. */
    private static void issueFreshCsrfToken(HttpServletRequest request) {
        Object token = request.getAttribute(CsrfToken.class.getName());
        if (token instanceof CsrfToken csrfToken) {
            csrfToken.getToken();
        }
    }
}
