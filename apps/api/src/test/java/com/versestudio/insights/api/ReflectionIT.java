package com.versestudio.insights.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.versestudio.ai.application.FakeAiProvider;
import com.versestudio.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** A reflection on the month (ADR 0010 §4): numbers and visible titles only. */
class ReflectionIT extends IntegrationTest {

    @Autowired
    private FakeAiProvider ai;

    private Session owner;
    private String word;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.19." + (int) (Math.random() * 200 + 1));
        ai.reset();
        word = "zq" + UUID.randomUUID().toString().substring(0, 8);
    }

    @AfterEach
    void companionBackOn() throws Exception {
        perform(put("/api/v1/companion/settings").content("{\"enabled\":true}"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private void poem(String title, boolean aiExcluded) throws Exception {
        perform(post("/api/v1/poems").content("""
                {"title":"%s","body":"body text %s","language":"gu","tags":["t%s"],"aiExcluded":%s}
                """.formatted(title, word, word, aiExcluded))).andExpect(status().isCreated());
    }

    @Test
    void reflectsFromNumbersAndVisibleTitlesOnly() throws Exception {
        poem("Open " + word, false);
        poem("Secret " + word, true);
        ai.reply("{\"reflection\":\"  You came back to rain this month.  \"}");
        perform(post("/api/v1/insights/reflection").content("{\"zone\":\"Asia/Kolkata\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reflection").value("You came back to rain this month."));

        var sent = ai.received().getFirst();
        assertThat(sent.model().name()).isEqualTo("gpt-6.1-terra");
        assertThat(sent.request().responseSchema().name()).isEqualTo("insights_reflection");
        String input = sent.request().input().getFirst().toString();
        assertThat(input).contains("Open " + word).contains("Gujarati").contains("t" + word)
                .doesNotContain("Secret " + word).doesNotContain("body text");
    }

    @Test
    void needsTheCompanionOnAndAKnownZone() throws Exception {
        perform(post("/api/v1/insights/reflection").content("{\"zone\":\"Mars/Olympus\"}")).andExpect(status().isBadRequest());
        perform(put("/api/v1/companion/settings").content("{\"enabled\":false}"));
        perform(post("/api/v1/insights/reflection").content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("AI_DISABLED"));
        assertThat(ai.received()).isEmpty();
    }
}
