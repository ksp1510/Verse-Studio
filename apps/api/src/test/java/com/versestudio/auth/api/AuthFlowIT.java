package com.versestudio.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mongodb.client.MongoClients;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.mongodb.MongoDBContainer;

/**
 * End-to-end session flow against a real MongoDB (sessions, users, audit logs).
 * Starts MongoDB with Testcontainers (needs Docker), or, when
 * {@code VERSE_TEST_MONGODB_URI} is set (e.g. {@code mongodb://localhost:27017}),
 * uses that server with a throwaway database that is dropped afterwards.
 * Each test uses its own client address so login throttling state does not
 * leak between tests.
 */
@SpringBootTest(properties = {
    "verse.owner.email=Owner@Example.com",
    "verse.owner.password=correct-horse-battery",
    "verse.owner.display-name=Test Poet",
    "verse.security.cookie-secure=false",
    "verse.security.max-login-failures=3"
})
@AutoConfigureMockMvc
class AuthFlowIT {

    private static final String EXTERNAL_MONGO_URI = System.getenv("VERSE_TEST_MONGODB_URI");
    private static final String DATABASE = "verse_studio_it_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        String serverUri;
        if (EXTERNAL_MONGO_URI != null && !EXTERNAL_MONGO_URI.isBlank()) {
            serverUri = EXTERNAL_MONGO_URI.replaceAll("/+$", "");
        } else {
            MongoDBContainer container = new MongoDBContainer("mongo:8.0");
            container.start(); // stopped by Testcontainers' reaper when the JVM exits
            serverUri = container.getConnectionString();
        }
        registry.add("spring.mongodb.uri", () -> serverUri + "/" + DATABASE);
    }

    @AfterAll
    static void dropExternalDatabase() {
        if (EXTERNAL_MONGO_URI != null && !EXTERNAL_MONGO_URI.isBlank()) {
            try (var client = MongoClients.create(EXTERNAL_MONGO_URI)) {
                client.getDatabase(DATABASE).drop();
            }
        }
    }

    @Autowired
    MockMvc mvc;

    private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder builder, String clientAddress) {
        return builder.with(request -> {
            request.setRemoteAddr(clientAddress);
            return request;
        });
    }

    private Cookie fetchCsrfCookie(String clientAddress) throws Exception {
        MvcResult result = mvc.perform(from(get("/api/v1/auth/csrf"), clientAddress))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.headerName").value("X-XSRF-TOKEN"))
                .andReturn();
        Cookie csrf = lastLiveCookie(result, "XSRF-TOKEN");
        assertThat(csrf).isNotNull();
        assertThat(csrf.isHttpOnly()).isFalse();
        return csrf;
    }

    /** Login first clears the old CSRF cookie (Max-Age=0), then sets a new one: take the live one. */
    private static Cookie lastLiveCookie(MvcResult result, String name) {
        Cookie found = null;
        for (Cookie cookie : result.getResponse().getCookies()) {
            if (cookie.getName().equals(name) && cookie.getMaxAge() != 0 && !cookie.getValue().isEmpty()) {
                found = cookie;
            }
        }
        return found;
    }

    private MvcResult login(String clientAddress, String password) throws Exception {
        Cookie csrf = fetchCsrfCookie(clientAddress);
        return mvc.perform(from(post("/api/v1/auth/login"), clientAddress)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"owner@example.com\",\"password\":\"" + password + "\"}"))
                .andReturn();
    }

    @Test
    void protectedEndpointsRequireASession() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.error.requestId").exists());
    }

    @Test
    void loginWithoutCsrfTokenIsRejected() throws Exception {
        mvc.perform(from(post("/api/v1/auth/login"), "10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"owner@example.com\",\"password\":\"correct-horse-battery\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_INVALID"));
    }

    @Test
    void fullSessionLifecycle() throws Exception {
        MvcResult loggedIn = login("10.0.0.2", "correct-horse-battery");
        assertThat(loggedIn.getResponse().getStatus()).isEqualTo(200);
        assertThat(loggedIn.getResponse().getContentAsString()).contains("\"email\":\"owner@example.com\"");

        Cookie session = loggedIn.getResponse().getCookie("VS_SESSION");
        assertThat(session).as("session cookie").isNotNull();
        assertThat(session.isHttpOnly()).isTrue();
        Cookie rotatedCsrf = lastLiveCookie(loggedIn, "XSRF-TOKEN");
        assertThat(rotatedCsrf).as("fresh CSRF cookie after login").isNotNull();

        mvc.perform(get("/api/v1/auth/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("owner@example.com"))
                .andExpect(jsonPath("$.data.displayName").value("Test Poet"));

        mvc.perform(post("/api/v1/auth/logout")
                        .cookie(session, rotatedCsrf)
                        .header("X-XSRF-TOKEN", rotatedCsrf.getValue()))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/auth/me").cookie(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsRejectedThenThrottled() throws Exception {
        for (int i = 0; i < 3; i++) {
            MvcResult result = login("10.0.0.3", "wrong-password");
            assertThat(result.getResponse().getStatus()).isEqualTo(401);
            assertThat(result.getResponse().getContentAsString()).contains("INVALID_CREDENTIALS");
        }

        MvcResult blocked = login("10.0.0.3", "correct-horse-battery");
        assertThat(blocked.getResponse().getStatus()).isEqualTo(429);
        assertThat(blocked.getResponse().getContentAsString()).contains("TOO_MANY_ATTEMPTS");

        assertThat(login("10.0.0.4", "correct-horse-battery").getResponse().getStatus())
                .as("other clients are unaffected")
                .isEqualTo(200);
    }

    @Test
    void invalidLoginBodiesAreValidated() throws Exception {
        Cookie csrf = fetchCsrfCookie("10.0.0.5");
        mvc.perform(from(post("/api/v1/auth/login"), "10.0.0.5")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
