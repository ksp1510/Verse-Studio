package com.versestudio.memory.application;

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
import com.versestudio.ai.domain.AiInteraction;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.memory.infrastructure.PoemEmbeddingRepository;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Meaning search: keeping the index current, privacy, and searching (ADR 0006 §6–§9). */
class SemanticIndexIT extends IntegrationTest {

    @Autowired
    private SemanticIndex index;
    @Autowired
    private SemanticSearch search;
    @Autowired
    private PoemEmbeddingRepository embeddings;
    @Autowired
    private PoetryQueryService poems;
    @Autowired
    private FakeAiProvider ai;
    @Autowired
    private MongoTemplate mongo;

    private Session owner;
    private String userId;
    /** A word no other test uses: these tests' poems share it, so they're similar to each other only. */
    private String word;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.10." + (int) (Math.random() * 200 + 1));
        userId = JsonPath.read(perform(get("/api/v1/auth/me")).andReturn().getResponse().getContentAsString(),
                "$.data.id");
        word = "zq" + UUID.randomUUID().toString().substring(0, 8);
        index.refresh(userId, 10_000); // other tests' poems, out of the way
        ai.reset();
    }

    @AfterEach
    void companionBackOn() throws Exception {
        perform(put("/api/v1/companion/settings").content("{\"enabled\":true}"));
        ai.reset();
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(String title, String body, boolean aiExcluded) throws Exception {
        return json(perform(post("/api/v1/poems").content("""
                {"title":"%s","body":"%s","language":"en","aiExcluded":%s}
                """.formatted(title, body, aiExcluded))).andExpect(status().isCreated())).read("$.data.id");
    }

    private void update(String id, String title, String body, String status, boolean aiExcluded) throws Exception {
        long revision = json(perform(get("/api/v1/poems/" + id))).read("$.data.revision", Long.class);
        perform(put("/api/v1/poems/" + id).content("""
                {"title":"%s","body":"%s","status":"%s","tags":[],"aiExcluded":%s,"expectedRevision":%d}
                """.formatted(title, body, status, aiExcluded, revision))).andExpect(status().isOk());
    }

    @Test
    void embedsVisiblePoemsAndKeepsUpWithEdits() throws Exception {
        String rain = poem("Rain " + word, "rain " + word + " on the tin roof", false);
        poem("Secret " + word, "a private " + word + " line", true);

        var done = index.refresh(userId, 100);

        assertThat(done.embedded()).isEqualTo(1);
        assertThat(ai.embedded()).singleElement().asString()
                .isEqualTo("Rain " + word + "\n\nrain " + word + " on the tin roof");
        assertThat(embeddings.findById(rain)).get().satisfies(e -> {
            assertThat(e.model()).isEqualTo("text-embedding-3-small");
            assertThat(e.vector()).hasSize(512);
        });
        var recorded = mongo.find(Query.query(Criteria.where("userId").is(userId)
                .and("purpose").is(AiPurpose.EMBEDDING_INDEX)), AiInteraction.class);
        assertThat(recorded).isNotEmpty().allSatisfy(r -> assertThat(r.model()).isEqualTo("text-embedding-3-small"));

        // Unchanged: nothing sent.
        ai.reset();
        assertThat(index.refresh(userId, 100).embedded()).isZero();
        assertThat(ai.embedded()).isEmpty();

        // A new status isn't what's embedded: checked, not sent again.
        update(rain, "Rain " + word, "rain " + word + " on the tin roof", "FINISHED", false);
        assertThat(index.status(userId).waiting()).isEqualTo(1);
        assertThat(index.refresh(userId, 100).embedded()).isZero();
        assertThat(ai.embedded()).isEmpty();
        assertThat(index.status(userId).waiting()).isZero();

        // New lines: embedded again.
        update(rain, "Rain " + word, "rain " + word + " and thunder", "DRAFT", false);
        assertThat(index.refresh(userId, 100).embedded()).isEqualTo(1);
        assertThat(ai.embedded()).singleElement().asString().contains("thunder");
    }

    @Test
    void forgetsPoemsKeptAwayTrashedOrDeleted() throws Exception {
        String kept = poem("Kept " + word, "kept " + word, false);
        String trashed = poem("Trashed " + word, "trashed " + word, false);
        String deleted = poem("Deleted " + word, "deleted " + word, false);
        index.refresh(userId, 100);
        assertThat(embeddings.findAllById(List.of(kept, trashed, deleted))).hasSize(3);

        update(kept, "Kept " + word, "kept " + word, "DRAFT", true);
        perform(delete("/api/v1/poems/" + trashed)).andExpect(status().isNoContent());
        perform(delete("/api/v1/poems/" + deleted)).andExpect(status().isNoContent());
        perform(delete("/api/v1/poems/" + deleted + "?permanent=true")).andExpect(status().isNoContent());
        // Deleted for good: gone at once, before any refresh.
        assertThat(embeddings.findById(deleted)).isEmpty();

        assertThat(index.refresh(userId, 100).removed()).isEqualTo(2);
        assertThat(embeddings.findAllById(List.of(kept, trashed))).isEmpty();
    }

    @Test
    void findsPoemsByMeaningButNeverOneKeptAway() throws Exception {
        String rain = poem("Monsoon " + word, "rain " + word + " gutter tin roof night", false);
        String dry = poem("Summer", "dust heat cracked earth", false);
        String secret = poem("Secret " + word, "rain " + word + " gutter tin roof night", true);
        index.refresh(userId, 100);

        var found = search.about(userId, "rain " + word + " on a tin roof", 5);
        assertThat(found).extracting(SemanticSearch.Match::poemId).contains(rain).doesNotContain(secret, dry);
        assertThat(found.getFirst().poemId()).isEqualTo(rain);
        assertThat(found.getFirst().strong()).isTrue();
        assertThat(mongo.count(Query.query(Criteria.where("userId").is(userId)
                .and("purpose").is(AiPurpose.EMBEDDING_QUERY)), AiInteraction.class)).isPositive();

        // Even with a stale vector, the poem is dropped when its summary is read.
        assertThat(poems.briefs(userId, List.of(secret, rain))).extracting(b -> b.id()).containsExactly(rain);

        // Other tests' poems may be about rain too: only this test's are checked.
        String second = poem("Gutter " + word, "rain " + word + " gutter night", false);
        List<String> similar = search.similarTo(userId, rain, 10).orElseThrow().stream()
                .map(SemanticSearch.Match::poemId).toList();
        assertThat(similar.getFirst()).isEqualTo(second);
        assertThat(similar).doesNotContain(rain, dry, secret);
        assertThat(search.similarTo(userId, secret, 5)).isEmpty();
    }

    @Test
    void doesNothingWhileTheCompanionIsOffOrTheProviderIsDown() throws Exception {
        String id = poem("Waiting " + word, "waiting " + word, false);
        perform(put("/api/v1/companion/settings").content("{\"enabled\":false}"));
        assertThat(index.refresh(userId, 100).embedded()).isZero();
        assertThat(ai.embedded()).isEmpty();
        assertThat(index.status(userId).available()).isFalse();

        perform(put("/api/v1/companion/settings").content("{\"enabled\":true}"));
        ai.failEmbeddings();
        assertThat(index.refresh(userId, 100).embedded()).isZero();
        assertThat(embeddings.findById(id)).isEmpty();

        ai.reset();
        assertThat(index.refresh(userId, 100).embedded()).isEqualTo(1);
    }

    @Test
    void forgetEverythingDropsTheIndexAndTheStatusShowsIt() throws Exception {
        poem("One " + word, "one " + word, false);
        poem("Two " + word, "two " + word, false);
        perform(get("/api/v1/memory/status"))
                .andExpect(jsonPath("$.data.index.available").value(true))
                .andExpect(jsonPath("$.data.index.model").value("text-embedding-3-small"))
                .andExpect(jsonPath("$.data.index.waiting").value(2));
        index.refresh(userId, 100);
        perform(get("/api/v1/memory/status")).andExpect(jsonPath("$.data.index.waiting").value(0));

        perform(delete("/api/v1/memory/memories?confirm=FORGET_EVERYTHING")).andExpect(status().isNoContent());
        assertThat(embeddings.findByUserId(userId)).isEmpty();
        perform(get("/api/v1/memory/status"))
                .andExpect(jsonPath("$.data.index.searchable").value(0));
    }
}
