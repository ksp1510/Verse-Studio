package com.versestudio.insights.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The insights endpoint over the real database (ADR 0010 §2). The owner is shared, so marked data is checked. */
class InsightsIT extends IntegrationTest {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.data.mongodb.core.MongoTemplate mongo;

    private Session owner;
    private String word;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.18." + (int) (Math.random() * 200 + 1));
        word = "zq" + UUID.randomUUID().toString().substring(0, 8);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(String language) throws Exception {
        return json(perform(post("/api/v1/poems").content("""
                {"title":"Title %s","body":"secret body %s\\nline two","language":"%s","tags":["%s"]}
                """.formatted(word, word, language, word))).andExpect(status().isCreated())).read("$.data.id");
    }

    @Test
    void insightsCoverTheLibraryWithoutPoemTextOrTheTrash() throws Exception {
        String kept = poem("zz");
        String trashed = poem("zy");
        perform(delete("/api/v1/poems/" + trashed)).andExpect(status().isNoContent());
        perform(post("/api/v1/poems/" + kept + "/versions").content("{\"label\":\"x\"}")).andExpect(status().is2xxSuccessful());
        String collection = json(perform(post("/api/v1/collections").content("{\"title\":\"Book " + word + "\"}"))).read("$.data.id");
        perform(put("/api/v1/collections/" + collection + "/poems/" + kept)).andExpect(status().isOk());

        ResultActions response = perform(get("/api/v1/insights?zone=Asia/Kolkata")).andExpect(status().isOk());
        String text = response.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(text).doesNotContain("secret body");
        DocumentContext insights = JsonPath.parse(text);

        assertThat(insights.read("$.data.languages[?(@.language == 'zz')].poems", List.class)).containsExactly(1);
        assertThat(insights.read("$.data.languages[?(@.language == 'zy')]", List.class)).isEmpty();
        assertThat(insights.read("$.data.collections[?(@.title == 'Book " + word + "')].poems", List.class)).containsExactly(1);
        // Today has the poems written and the version saved.
        assertThat(insights.read("$.data.activity.days[-1].count", Integer.class)).isGreaterThanOrEqualTo(2);
        assertThat(insights.read("$.data.activity.currentStreak", Integer.class)).isGreaterThanOrEqualTo(1);
        assertThat(insights.read("$.data.months.length()", Integer.class)).isEqualTo(12);
        assertThat(insights.read("$.data.rhythm.counts.length()", Integer.class)).isEqualTo(7);
        assertThat(insights.read("$.data.timeline[?(@.kind == 'COLLECTION')].text", List.class))
                .contains("Started the collection “Book " + word + "”");
        assertThat(insights.read("$.data.noticed", List.class)).isNotNull();
    }

    @Test
    void poemsWithMissingFieldsDontBreakInsights() throws Exception {
        String userId = json(perform(get("/api/v1/auth/me"))).read("$.data.id");
        // Only Insights is meant to cope with such a document: remove it so other tests' owner stays clean.
        var bare = mongo.insert(new org.bson.Document("userId", userId).append("title", "Bare " + word)
                .append("createdAt", new java.util.Date()), "poems");
        try {
            DocumentContext insights = json(perform(get("/api/v1/insights")).andExpect(status().isOk()));
            assertThat(insights.read("$.data.languages[?(@.language == 'und')].poems", List.class)).isNotEmpty();
        } finally {
            mongo.remove(new org.springframework.data.mongodb.core.query.Query(
                    org.springframework.data.mongodb.core.query.Criteria.where("_id").is(bare.get("_id"))), "poems");
        }
    }

    @Test
    void anUnknownTimeZoneIsRefused() throws Exception {
        perform(get("/api/v1/insights?zone=Mars/Olympus")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        perform(get("/api/v1/insights")).andExpect(status().isOk());
    }

    @Test
    void insightsNeedASignedInWriter() throws Exception {
        mvc.perform(get("/api/v1/insights")).andExpect(status().isUnauthorized());
    }
}
