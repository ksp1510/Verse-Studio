package com.versestudio.sync.api;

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
import com.versestudio.sync.application.SyncCursor;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The offline-sync API (ADR 0004): idempotent creates and the change feed. */
class SyncIT extends IntegrationTest {

    private Session owner;

    @BeforeEach
    void signIn() throws Exception {
        owner = signIn("10.0.3." + (int) (Math.random() * 200 + 1));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private DocumentContext changes(String since, int limit) throws Exception {
        var request = get("/api/v1/sync/changes").param("limit", String.valueOf(limit));
        if (since != null) {
            request.param("since", since);
        }
        return json(perform(request).andExpect(status().isOk()));
    }

    /** Follows the cursor until there's nothing more; returns everything seen and the final cursor. */
    private record Drained(List<String> poems, List<String> collections, List<String> deletions, String cursor) {
    }

    private Drained drain(String since, int limit) throws Exception {
        List<String> poems = new ArrayList<>();
        List<String> collections = new ArrayList<>();
        List<String> deletions = new ArrayList<>();
        String cursor = since;
        for (int page = 0; page < 1_000; page++) {
            DocumentContext changes = changes(cursor, limit);
            poems.addAll(changes.read("$.data.poems[*].id"));
            collections.addAll(changes.read("$.data.collections[*].id"));
            List<String> kinds = changes.read("$.data.deletions[*].kind");
            List<String> ids = changes.read("$.data.deletions[*].id");
            for (int i = 0; i < ids.size(); i++) {
                deletions.add(kinds.get(i) + ":" + ids.get(i));
            }
            cursor = changes.read("$.data.cursor");
            if (!changes.read("$.data.hasMore", Boolean.class)) {
                return new Drained(poems, collections, deletions, cursor);
            }
        }
        throw new AssertionError("change feed never finished");
    }

    /**
     * Tests run with verse.sync.settle=0s; production holds back the last 2s.
     * Step past the millisecond the cursor ends on, as real time would.
     */
    private static void settle() throws InterruptedException {
        Thread.sleep(5);
    }

    @Test
    void theFeedRequiresASession() throws Exception {
        mvc.perform(get("/api/v1/sync/changes")).andExpect(status().isUnauthorized());
    }

    @Test
    void createsWithAClientIdAreIdempotent() throws Exception {
        String clientId = UUID.randomUUID().toString();
        String body = """
                {"title":"Offline","body":"written on a train","clientId":"%s","writtenAt":"2026-11-30T08:15:00Z"}
                """.formatted(clientId);

        DocumentContext first = json(perform(post("/api/v1/poems").content(body)).andExpect(status().isCreated()));
        DocumentContext again = json(perform(post("/api/v1/poems").content(body)).andExpect(status().isOk()));
        assertThat(again.read("$.data.id", String.class)).isEqualTo(first.read("$.data.id", String.class));
        assertThat(first.read("$.data.clientId", String.class)).isEqualTo(clientId);
        assertThat(first.read("$.data.writtenAt", String.class)).isEqualTo("2026-11-30T08:15:00Z");

        // A future writtenAt is clamped to now.
        DocumentContext future = json(perform(post("/api/v1/poems").content("""
                {"title":"Later","writtenAt":"2999-01-01T00:00:00Z"}
                """)).andExpect(status().isCreated()));
        assertThat(Instant.parse(future.read("$.data.writtenAt", String.class))).isBefore(Instant.now().plusSeconds(1));

        perform(post("/api/v1/poems").content("{\"title\":\"x\",\"clientId\":\"not-a-uuid\"}"))
                .andExpect(status().isBadRequest());

        String collectionClientId = UUID.randomUUID().toString();
        String collection = "{\"title\":\"Trip\",\"clientId\":\"%s\"}".formatted(collectionClientId);
        String collectionId = json(perform(post("/api/v1/collections").content(collection))
                .andExpect(status().isCreated())).read("$.data.id");
        perform(post("/api/v1/collections").content(collection)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(collectionId))
                .andExpect(jsonPath("$.data.clientId").value(collectionClientId));
    }

    @Test
    void theFeedSendsEveryChangeOnceAndThenOnlyWhatsNew() throws Exception {
        String kept = json(perform(post("/api/v1/poems").content("{\"title\":\"Kept\",\"body\":\"a\"}"))
                .andExpect(status().isCreated())).read("$.data.id");
        String doomed = json(perform(post("/api/v1/poems").content("{\"title\":\"Doomed\",\"body\":\"b\"}"))
                .andExpect(status().isCreated())).read("$.data.id");
        DocumentContext collection = json(perform(post("/api/v1/collections").content("{\"title\":\"Feed\"}"))
                .andExpect(status().isCreated()));
        String collectionId = collection.read("$.data.id");

        // A full download in small pages: everything arrives, nothing twice.
        Drained full = drain(null, 2);
        assertThat(full.poems()).contains(kept, doomed).doesNotHaveDuplicates();
        assertThat(full.collections()).contains(collectionId).doesNotHaveDuplicates();

        // Caught up: nothing new.
        Drained idle = drain(full.cursor(), 50);
        assertThat(idle.poems()).isEmpty();
        assertThat(idle.collections()).isEmpty();
        assertThat(idle.deletions()).isEmpty();

        settle();
        // Edit one poem, delete the other for good, delete the collection.
        long revision = json(perform(get("/api/v1/poems/" + kept))).read("$.data.revision", Long.class);
        perform(put("/api/v1/poems/" + kept).content("""
                {"title":"Kept","body":"a, revised","language":"en","status":"DRAFT","tags":[],"expectedRevision":%d}
                """.formatted(revision))).andExpect(status().isOk());
        perform(delete("/api/v1/poems/" + doomed)).andExpect(status().isNoContent());
        perform(delete("/api/v1/poems/" + doomed).param("permanent", "true")).andExpect(status().isNoContent());
        perform(delete("/api/v1/collections/" + collectionId)).andExpect(status().isNoContent());

        Drained delta = drain(idle.cursor(), 50);
        assertThat(delta.poems()).containsExactly(kept);
        assertThat(delta.collections()).isEmpty();
        assertThat(delta.deletions()).containsExactlyInAnyOrder("POEM:" + doomed, "COLLECTION:" + collectionId);

        DocumentContext latest = changes(full.cursor(), 50);
        assertThat(latest.read("$.data.poems[?(@.id == '" + kept + "')].body", List.class)).containsExactly("a, revised");
    }

    @Test
    void trashedPoemsTravelWithTheirDeletedAt() throws Exception {
        String cursor = drain(null, 500).cursor();
        settle();
        String id = json(perform(post("/api/v1/poems").content("{\"title\":\"Binned\"}"))
                .andExpect(status().isCreated())).read("$.data.id");
        perform(delete("/api/v1/poems/" + id)).andExpect(status().isNoContent());

        DocumentContext changes = changes(cursor, 50);
        assertThat(changes.read("$.data.poems[*].id", List.class)).containsExactly(id);
        assertThat(changes.read("$.data.poems[0].deletedAt", String.class)).isNotBlank();
    }

    @Test
    void oldOrUnreadableCursorsAreRejected() throws Exception {
        var old = new SyncCursor.Position(Instant.now().minus(91, ChronoUnit.DAYS), "");
        perform(get("/api/v1/sync/changes").param("since", new SyncCursor(old, old, old).encode()))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.error.code").value("SYNC_RESET"));
        perform(get("/api/v1/sync/changes").param("since", "garbage"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void cursorsRoundTrip() {
        var position = new SyncCursor.Position(Instant.parse("2026-12-04T10:00:00.123Z"), "abc123");
        var cursor = new SyncCursor(position, SyncCursor.START.collections(), position);
        assertThat(SyncCursor.decode(cursor.encode())).isEqualTo(cursor);
        assertThat(SyncCursor.decode(null)).isEqualTo(SyncCursor.START);
    }
}
