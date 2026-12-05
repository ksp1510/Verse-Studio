package com.versestudio.literary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.ai.application.FakeAiProvider;
import com.versestudio.literary.infrastructure.PoemAnalysisRepository;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** A structured, grounded, kept analysis of one poem (ADR 0007 §3). */
class AnalysisIT extends IntegrationTest {

    /** What the model returns: one real quote and one invented in each list, an invented strongest line. */
    private static final String REPLY = """
            {"summary":"A night of rain as unanswered correspondence.",
             "originality":{"score":12,"reason":"The letter conceit is fresh."},
             "imagery":[{"quote":"The rain writes letters","note":"Rain as a writer."},
                        {"quote":"the moon reads them","note":"Invented."}],
             "sound":[{"quote":"tin roof","note":"Hard consonants."}],
             "form":"Two stanzas.","tone":"Lonely, wry.",
             "strongest":{"quote":"no one answers but the storm","why":"Invented."},
             "toWorkOn":[{"quote":"all night,","suggestion":"Cut the comma."}],
             "titles":["Letters"," Gutter Mail ","Tin Roof","Extra"]}
            """;

    @Autowired
    private FakeAiProvider ai;
    @Autowired
    private PoemAnalysisRepository analyses;

    private Session owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.11." + (int) (Math.random() * 200 + 1));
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

    private String poem(boolean aiExcluded) throws Exception {
        return json(perform(post("/api/v1/poems").content("""
                {"title":"Monsoon","body":"The rain writes letters\\non the tin roof all night,\\nand no one answers but the gutter.","language":"en","aiExcluded":%s}
                """.formatted(aiExcluded))).andExpect(status().isCreated())).read("$.data.id");
    }

    private void update(String id, String body, String status) throws Exception {
        long revision = json(perform(get("/api/v1/poems/" + id))).read("$.data.revision", Long.class);
        perform(put("/api/v1/poems/" + id).content("""
                {"title":"Monsoon","body":"%s","status":"%s","tags":[],"expectedRevision":%d}
                """.formatted(body, status, revision))).andExpect(status().isOk());
    }

    @Test
    void analysesWithTheDeepModelKeepsOnlyRealQuotesAndKeepsTheResult() throws Exception {
        String id = poem(false);
        perform(get("/api/v1/literary/poems/" + id + "/analysis"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").doesNotExist());

        ai.reply(REPLY);
        perform(post("/api/v1/literary/poems/" + id + "/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(true))
                .andExpect(jsonPath("$.data.model").value("gpt-6.2-sol"))
                .andExpect(jsonPath("$.data.analysis.originality.score").value(10))
                .andExpect(jsonPath("$.data.analysis.imagery.length()").value(1))
                .andExpect(jsonPath("$.data.analysis.imagery[0].quote").value("The rain writes letters"))
                .andExpect(jsonPath("$.data.analysis.sound.length()").value(1))
                .andExpect(jsonPath("$.data.analysis.strongest").doesNotExist())
                .andExpect(jsonPath("$.data.analysis.toWorkOn[0].suggestion").value("Cut the comma."))
                .andExpect(jsonPath("$.data.analysis.titles.length()").value(3))
                .andExpect(jsonPath("$.data.analysis.titles[1]").value("Gutter Mail"));

        var sent = ai.received().getFirst();
        assertThat(sent.model().name()).isEqualTo("gpt-6.2-sol");
        assertThat(sent.request().responseSchema().name()).isEqualTo("poem_analysis");
        assertThat(sent.request().responseSchema().schema()).containsKey("properties");
        assertThat(sent.request().tools()).isEmpty();
        assertThat(sent.request().input()).singleElement().asString().contains("The rain writes letters");

        // Kept: shown again without a model call, and still current after a status change.
        ai.reset();
        update(id, "The rain writes letters\\non the tin roof all night,\\nand no one answers but the gutter.", "FINISHED");
        perform(get("/api/v1/literary/poems/" + id + "/analysis"))
                .andExpect(jsonPath("$.data.current").value(true))
                .andExpect(jsonPath("$.data.analysis.summary").value("A night of rain as unanswered correspondence."));
        assertThat(ai.received()).isEmpty();

        // The text changed: no longer current.
        update(id, "The rain writes letters all night.", "FINISHED");
        perform(get("/api/v1/literary/poems/" + id + "/analysis")).andExpect(jsonPath("$.data.current").value(false));
    }

    @Test
    void aPoemKeptAwayCantBeAnalysed() throws Exception {
        String id = poem(true);
        perform(post("/api/v1/literary/poems/" + id + "/analysis")).andExpect(status().isNotFound());
        perform(get("/api/v1/literary/poems/" + id + "/analysis")).andExpect(status().isNotFound());
        assertThat(ai.received()).isEmpty();
    }

    @Test
    void needsTheCompanionOn() throws Exception {
        String id = poem(false);
        perform(put("/api/v1/companion/settings").content("{\"enabled\":false}"));
        perform(post("/api/v1/literary/poems/" + id + "/analysis"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AI_DISABLED"));
        assertThat(ai.received()).isEmpty();
    }

    @Test
    void aFailedOrUnreadableReplyKeepsNothing() throws Exception {
        String id = poem(false);
        ai.fail();
        perform(post("/api/v1/literary/poems/" + id + "/analysis"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("AI_UNAVAILABLE"));
        ai.reply("not json");
        perform(post("/api/v1/literary/poems/" + id + "/analysis")).andExpect(status().isServiceUnavailable());
        assertThat(analyses.findById(id)).isEmpty();
    }

    @Test
    void deletingThePoemDeletesItsAnalysis() throws Exception {
        String id = poem(false);
        ai.reply(REPLY);
        perform(post("/api/v1/literary/poems/" + id + "/analysis")).andExpect(status().isOk());
        perform(delete("/api/v1/poems/" + id)).andExpect(status().isNoContent());
        perform(delete("/api/v1/poems/" + id + "?permanent=true")).andExpect(status().isNoContent());
        assertThat(analyses.findById(id)).isEmpty();
    }

    @Test
    void needsSigningIn() throws Exception {
        mvc.perform(get("/api/v1/literary/poems/x/analysis")).andExpect(status().isUnauthorized());
    }
}
