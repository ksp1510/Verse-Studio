package com.versestudio.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Base for end-to-end tests against a real MongoDB ({@link TestMongo}). Keep the
 * configuration here so all subclasses share one Spring context. Tests that log in
 * use their own client address so login throttling state does not leak between them.
 */
@SpringBootTest(properties = {
    "verse.owner.email=Owner@Example.com",
    "verse.owner.password=" + IntegrationTest.OWNER_PASSWORD,
    "verse.owner.display-name=Test Poet",
    "verse.security.cookie-secure=false",
    "verse.security.max-login-failures=3",
    "verse.poems.auto-version-interval=0s",
    "verse.sync.settle=0s",
    "verse.memory.indexer.enabled=false"
})
@AutoConfigureMockMvc
@Import(FakeAiConfig.class)
public abstract class IntegrationTest {

    protected static final String OWNER_EMAIL = "owner@example.com";
    protected static final String OWNER_PASSWORD = "correct-horse-battery";

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", TestMongo::uri);
    }

    @Autowired
    protected MockMvc mvc;

    /** A signed-in browser: the session cookie plus the current CSRF cookie. */
    protected record Session(Cookie session, Cookie csrf) {

        /** Adds the cookies, the CSRF header and a JSON content type. */
        public MockHttpServletRequestBuilder apply(MockHttpServletRequestBuilder builder) {
            return builder.cookie(session, csrf)
                    .header("X-XSRF-TOKEN", csrf.getValue())
                    .contentType(MediaType.APPLICATION_JSON);
        }
    }

    protected static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder builder, String clientAddress) {
        return builder.with(request -> {
            request.setRemoteAddr(clientAddress);
            return request;
        });
    }

    protected Cookie fetchCsrfCookie(String clientAddress) throws Exception {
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
    protected static Cookie lastLiveCookie(MvcResult result, String name) {
        Cookie found = null;
        for (Cookie cookie : result.getResponse().getCookies()) {
            if (cookie.getName().equals(name) && cookie.getMaxAge() != 0 && !cookie.getValue().isEmpty()) {
                found = cookie;
            }
        }
        return found;
    }

    protected MvcResult login(String clientAddress, String password) throws Exception {
        Cookie csrf = fetchCsrfCookie(clientAddress);
        return mvc.perform(from(post("/api/v1/auth/login"), clientAddress)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + OWNER_EMAIL + "\",\"password\":\"" + password + "\"}"))
                .andReturn();
    }

    protected Session signIn(String clientAddress) throws Exception {
        MvcResult result = login(clientAddress, OWNER_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        Cookie session = result.getResponse().getCookie("VS_SESSION");
        assertThat(session).as("session cookie").isNotNull();
        return new Session(session, lastLiveCookie(result, "XSRF-TOKEN"));
    }
}
