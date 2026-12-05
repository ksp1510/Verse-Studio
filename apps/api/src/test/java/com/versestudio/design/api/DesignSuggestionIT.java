package com.versestudio.design.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.ai.application.FakeAiProvider;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Suggest a design (ADR 0008 §4): the model's answer is checked before it reaches the editor. */
class DesignSuggestionIT extends IntegrationTest {

    @Autowired
    private FakeAiProvider ai;

    private Session owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.15." + (int) (Math.random() * 200 + 1));
        ai.reset();
    }

    @AfterEach
    void companionBackOn() throws Exception {
        perform(put("/api/v1/companion/settings").content("{\"enabled\":true}"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(String body, boolean aiExcluded) throws Exception {
        return json(perform(post("/api/v1/poems").content("""
                {"title":"Monsoon","body":"%s","language":"en","aiExcluded":%s}
                """.formatted(body, aiExcluded))).andExpect(status().isCreated())).read("$.data.id");
    }

    private ResultActions suggest(String poemId) throws Exception {
        return perform(post("/api/v1/design/suggestions").content("{\"poemId\":\"" + poemId + "\"}"));
    }

    @Test
    void returnsTheSuggestionWithTheRangeKeptToTheTextAndReadableColours() throws Exception {
        String id = poem("one\\ntwo\\n\\nthree\\nfour", false);
        // Lines 3 to 5: starts on a blank line, so it begins at "three"; light text on a light background is fixed.
        ai.reply("""
                {"lineStart":3,"lineEnd":5,"template":"DUSK","font":"HAND","background":"#F6D5B8",
                 "gradientEnd":"#e8a0a8","textColor":"#ffffff","accentColor":"#6d2e46","reason":"The turn lands here."}
                """);
        DocumentContext made = json(suggest(id).andExpect(status().isOk()));

        assertThat(made.read("$.data.lines", List.class)).containsExactly(3, 4);
        assertThat(made.read("$.data.template", String.class)).isEqualTo("DUSK");
        assertThat(made.read("$.data.font", String.class)).isEqualTo("HAND");
        assertThat(made.read("$.data.background", List.class)).containsExactly("#f6d5b8", "#e8a0a8");
        assertThat(made.read("$.data.textColor", String.class)).isEqualTo("#1a1a1a");
        assertThat(made.read("$.data.reason", String.class)).isEqualTo("The turn lands here.");

        var sent = ai.received().getFirst();
        assertThat(sent.model().name()).isEqualTo("gpt-6.1-terra");
        assertThat(sent.request().responseSchema().name()).isEqualTo("design_suggestion");
        assertThat(sent.request().input().getFirst().toString()).contains("1: one").contains("3: (blank)");
    }

    @Test
    void badValuesFallBackAndTooManyLinesAreCut() throws Exception {
        String id = poem(String.join("\\n", java.util.Collections.nCopies(12, "a line")), false);
        ai.reply("""
                {"lineStart":20,"lineEnd":1,"template":"NEON","font":"SERIF","background":"blue",
                 "gradientEnd":"nope","textColor":"#222222","accentColor":"red","reason":" Short. "}
                """);
        DocumentContext made = json(suggest(id).andExpect(status().isOk()));
        assertThat(made.read("$.data.lines", List.class)).containsExactly(0, 1, 2, 3, 4, 5, 6, 7);
        assertThat(made.read("$.data.template", String.class)).isEqualTo("PAPER");
        assertThat(made.read("$.data.background", List.class)).containsExactly("#f7f3ec");
        assertThat(made.read("$.data.textColor", String.class)).isEqualTo("#222222");
        assertThat(made.read("$.data.accentColor", String.class)).isEqualTo("#222222");
        assertThat(made.read("$.data.reason", String.class)).isEqualTo("Short.");
    }

    @Test
    void aOneLineChoiceIsWidenedToTwo() throws Exception {
        String id = poem("first\\n\\nsecond\\nthird", false);
        ai.reply("""
                {"lineStart":1,"lineEnd":1,"template":"NIGHT","font":"SERIF","background":"#0f1724",
                 "gradientEnd":null,"textColor":"#f1ece2","accentColor":"#c9a66b","reason":"r"}
                """);
        assertThat(json(suggest(id).andExpect(status().isOk())).read("$.data.lines", List.class))
                .containsExactly(0, 1, 2);
    }

    @Test
    void keptAwayPoemsAndAnOffCompanionAreRefused() throws Exception {
        String secret = poem("hidden\\nlines", true);
        suggest(secret).andExpect(status().isNotFound());

        String open = poem("open\\nlines", false);
        perform(put("/api/v1/companion/settings").content("{\"enabled\":false}"));
        suggest(open).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("AI_DISABLED"));
        assertThat(ai.received()).isEmpty();
    }
}
