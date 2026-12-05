package com.versestudio.literary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.ai.application.FakeAiProvider;
import com.versestudio.literary.infrastructure.InspirationSetRepository;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Writing prompts drawn from the writer's own work (ADR 0007 §5). */
class InspirationIT extends IntegrationTest {

    @Autowired
    private FakeAiProvider ai;
    @Autowired
    private InspirationSetRepository sets;

    private Session owner;
    private String word;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.14." + (int) (Math.random() * 200 + 1));
        ai.reset();
        word = "zq" + UUID.randomUUID().toString().substring(0, 8);
    }

    @AfterEach
    void companionBackOn() throws Exception {
        perform(put("/api/v1/companion/settings").content("{\"enabled\":true}"));
        perform(put("/api/v1/memory/settings").content("{\"memoryEnabled\":true}"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(String title, boolean aiExcluded) throws Exception {
        return json(perform(post("/api/v1/poems").content("""
                {"title":"%s","body":"%s opening line\\nsecond","language":"en","aiExcluded":%s}
                """.formatted(title, title, aiExcluded))).andExpect(status().isCreated())).read("$.data.id");
    }

    private static String reply(String revisitId) {
        return """
                {"prompts":[
                  {"kind":"THEME","title":"Rain as letters","prompt":"Write the reply the gutter never sends.","poemId":null},
                  {"kind":"REVISIT","title":"Back to the draft","prompt":"Give it a new last line.","poemId":"%s"},
                  {"kind":"REVISIT","title":"Invented","prompt":"Return to a poem that doesn't exist.","poemId":"nope"},
                  {"kind":"FORM","title":"A ghazal","prompt":"Try couplets with a refrain.","poemId":"ignored"},
                  {"kind":"WILDCARD","title":"Empty","prompt":"  ","poemId":null},
                  {"kind":"THEME","title":"Two","prompt":"Two.","poemId":null},
                  {"kind":"THEME","title":"Three","prompt":"Three.","poemId":null},
                  {"kind":"THEME","title":"Four","prompt":"Four.","poemId":null}
                ]}
                """.formatted(revisitId);
    }

    @Test
    void makesPromptsFromTheWritersVisibleWorkAndKeepsTheLatest() throws Exception {
        String draft = poem("Draft " + word, false);
        poem("Secret " + word, true);
        perform(post("/api/v1/memory/memories").content("{\"kind\":\"PROJECT\",\"text\":\"A monsoon chapbook " + word + "\"}"))
                .andExpect(status().isCreated());
        perform(get("/api/v1/literary/inspiration")).andExpect(status().isOk());

        ai.reply(reply(draft));
        DocumentContext made = json(perform(post("/api/v1/literary/inspiration")).andExpect(status().isOk()));

        // Six at most; an empty one dropped; an unknown poem id removed (REVISIT becomes THEME); FORM has no poem.
        assertThat(made.read("$.data.prompts.length()", Integer.class)).isEqualTo(6);
        assertThat(made.read("$.data.prompts[1].kind", String.class)).isEqualTo("REVISIT");
        assertThat(made.read("$.data.prompts[1].poemId", String.class)).isEqualTo(draft);
        assertThat(made.read("$.data.prompts[2].kind", String.class)).isEqualTo("THEME");
        assertThat(made.read("$.data.prompts[2].poemId", String.class)).isNull();
        assertThat(made.read("$.data.prompts[3].poemId", String.class)).isNull();
        assertThat(made.read("$.data.prompts[*].title", java.util.List.class)).doesNotContain("Empty");

        var sent = ai.received().getFirst();
        assertThat(sent.model().name()).isEqualTo("gpt-6.1-terra");
        assertThat(sent.request().responseSchema().name()).isEqualTo("writing_prompts");
        String input = sent.request().input().getFirst().toString();
        assertThat(input).contains("Draft " + word).contains(draft).contains("A monsoon chapbook " + word)
                .doesNotContain("Secret " + word);

        // Kept: shown again without a model call.
        ai.reset();
        perform(get("/api/v1/literary/inspiration"))
                .andExpect(jsonPath("$.data.prompts[0].title").value("Rain as letters"));
        assertThat(ai.received()).isEmpty();
    }

    @Test
    void memoriesAreLeftOutWhileMemoryIsOff() throws Exception {
        perform(post("/api/v1/memory/memories").content("{\"kind\":\"STYLE\",\"text\":\"Short lines " + word + "\"}"));
        perform(put("/api/v1/memory/settings").content("{\"memoryEnabled\":false}"));
        ai.reply(reply("x"));
        perform(post("/api/v1/literary/inspiration")).andExpect(status().isOk());
        assertThat(ai.received().getFirst().request().input().getFirst().toString()).doesNotContain("Short lines " + word);
    }

    @Test
    void needsTheCompanionOnAndKeepsOnlyTheLatestTen() throws Exception {
        perform(put("/api/v1/companion/settings").content("{\"enabled\":false}"));
        perform(post("/api/v1/literary/inspiration"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AI_DISABLED"));
        perform(put("/api/v1/companion/settings").content("{\"enabled\":true}"));

        for (int i = 0; i < 12; i++) {
            ai.reply(reply("x"));
            perform(post("/api/v1/literary/inspiration")).andExpect(status().isOk());
        }
        String userId = json(perform(get("/api/v1/auth/me"))).read("$.data.id");
        assertThat(sets.findByUserIdOrderByCreatedAtDesc(userId)).hasSize(10);
    }
}
