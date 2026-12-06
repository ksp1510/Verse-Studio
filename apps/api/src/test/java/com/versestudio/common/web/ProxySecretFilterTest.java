package com.versestudio.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class ProxySecretFilterTest {

    private static final String SECRET = "s3cret-shared-with-the-web-app";

    private final AtomicReference<String> seenRemoteAddr = new AtomicReference<>();
    private final FilterChain chain = (req, res) -> seenRemoteAddr.set(req.getRemoteAddr());

    private static ProxySecretFilter filter(String secret) {
        return new ProxySecretFilter(secret, JsonMapper.builder().build());
    }

    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRemoteAddr("10.0.0.7");
        return request;
    }

    @Test
    void doesNothingWithoutAConfiguredSecret() throws Exception {
        MockHttpServletRequest request = request("/api/v1/auth/me");
        request.addHeader(ProxySecretFilter.CLIENT_IP_HEADER, "203.0.113.9");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter("").doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seenRemoteAddr.get()).isEqualTo("10.0.0.7");
    }

    @Test
    void refusesARequestWithoutTheSecret() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter(SECRET).doFilter(request("/api/v1/poems"), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"FORBIDDEN\"");
        assertThat(seenRemoteAddr.get()).isNull();
    }

    @Test
    void refusesAWrongSecret() throws Exception {
        MockHttpServletRequest request = request("/api/v1/poems");
        request.addHeader(ProxySecretFilter.SECRET_HEADER, SECRET + "x");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter(SECRET).doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(seenRemoteAddr.get()).isNull();
    }

    @Test
    void withTheSecretTheVisitorAddressBecomesTheRemoteAddress() throws Exception {
        MockHttpServletRequest request = request("/api/v1/auth/login");
        request.addHeader(ProxySecretFilter.SECRET_HEADER, SECRET);
        request.addHeader(ProxySecretFilter.CLIENT_IP_HEADER, "2001:db8::1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter(SECRET).doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seenRemoteAddr.get()).isEqualTo("2001:db8::1");
    }

    @Test
    void ignoresAMalformedVisitorAddress() throws Exception {
        MockHttpServletRequest request = request("/api/v1/auth/login");
        request.addHeader(ProxySecretFilter.SECRET_HEADER, SECRET);
        request.addHeader(ProxySecretFilter.CLIENT_IP_HEADER, "evil.example.com");

        filter(SECRET).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(seenRemoteAddr.get()).isEqualTo("10.0.0.7");
    }

    @Test
    void alwaysAllowsHealthChecks() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter(SECRET).doFilter(request("/actuator/health/readiness"), response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seenRemoteAddr.get()).isEqualTo("10.0.0.7");
    }
}
