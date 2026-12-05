package com.versestudio.publishing.api;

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

/** Suggest a caption (ADR 0009 §2). */
class CaptionIT extends IntegrationTest {

    @Autowired
    private FakeAiProvider ai;

    private Session owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.17." + (int) (Math.random() * 200 + 1));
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
                {"title":"Monsoon","body":"first line\\nsecond line\\nthird line","language":"gu","tags":["rain"],"aiExcluded":%s}
                """.formatted(aiExcluded))).andExpect(status().isCreated())).read("$.data.id");
    }

    @Test
    void draftsACaptionKnowingWhichLinesTheImageShows() throws Exception {
        String poemId = poem(false);
        String designId = json(perform(post("/api/v1/design/designs").content("{\"poemId\":\"" + poemId + "\"}"))).read("$.data.id");
        perform(put("/api/v1/design/designs/" + designId).content("""
                {"name":"d","format":"SQUARE","template":"PAPER","style":{"font":"SERIF","textScale":1,"lineHeight":1.6,
                 "align":"CENTER","background":["#ffffff"],"textColor":"#111111","accentColor":"#333333","frame":"NONE",
                 "showTitle":true,"showSignature":true},"lines":[1],"expectedRevision":0}
                """)).andExpect(status().isOk());
        ai.reply("""
                {"caption":"What does the rain owe the roof?","hashtags":["#poetry","Poetry","gujaratipoetry","rain drops"]}
                """);
        DocumentContext made = json(perform(post("/api/v1/publishing/captions").content(
                "{\"poemId\":\"" + poemId + "\",\"designId\":\"" + designId + "\",\"kind\":\"FEED\"}")).andExpect(status().isOk()));
        assertThat(made.read("$.data.caption", String.class)).isEqualTo("What does the rain owe the roof?");
        assertThat(made.read("$.data.hashtags", List.class)).containsExactly("poetry", "gujaratipoetry", "rain_drops");

        var sent = ai.received().getFirst();
        assertThat(sent.model().name()).isEqualTo("gpt-6.1-terra");
        assertThat(sent.request().responseSchema().name()).isEqualTo("instagram_caption");
        String input = sent.request().input().getFirst().toString();
        assertThat(input).contains("\"linesInTheImage\":[\"second line\"]").contains("\"language\":\"gu\"")
                .contains("feed post");
    }

    @Test
    void keptAwayPoemsAndAnOffCompanionAreRefused() throws Exception {
        perform(post("/api/v1/publishing/captions").content("{\"poemId\":\"" + poem(true) + "\"}"))
                .andExpect(status().isNotFound());
        String open = poem(false);
        perform(put("/api/v1/companion/settings").content("{\"enabled\":false}"));
        perform(post("/api/v1/publishing/captions").content("{\"poemId\":\"" + open + "\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("AI_DISABLED"));
        assertThat(ai.received()).isEmpty();
    }
}
