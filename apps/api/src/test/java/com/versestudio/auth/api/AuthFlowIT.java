package com.versestudio.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.versestudio.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** End-to-end session flow against a real MongoDB (sessions, users, audit logs). */
class AuthFlowIT extends IntegrationTest {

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
