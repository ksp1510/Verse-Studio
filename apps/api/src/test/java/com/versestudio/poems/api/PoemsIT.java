package com.versestudio.poems.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemContent;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.poems.infrastructure.PoemRepository;
import com.versestudio.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Poems and versions end to end. Tests share one database, so each uses its own marker word. */
class PoemsIT extends IntegrationTest {

    @Autowired
    PoemRepository poemRepository;

    private Session owner;
    private String marker;

    @BeforeEach
    void signIn() throws Exception {
        owner = signIn("10.0.1." + (int) (Math.random() * 200 + 1));
        marker = "m" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private ResultActions perform(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString());
    }

    private DocumentContext create(String body) throws Exception {
        return json(perform(post("/api/v1/poems").content(body)).andExpect(status().isCreated()));
    }

    private static String update(String title, String body, long expectedRevision) {
        return """
                {"title":"%s","body":"%s","language":"en","status":"DRAFT","tags":[],"expectedRevision":%d}
                """.formatted(title, body, expectedRevision);
    }

    @Test
    void poemsRequireASession() throws Exception {
        mvc.perform(get("/api/v1/poems")).andExpect(status().isUnauthorized());
    }

    @Test
    void createReadUpdateTrashRestoreAndDelete() throws Exception {
        DocumentContext created = create("""
                {"title":"  Monsoon  ","body":"Rain on tin\\r\\n\\nroofs again","language":"en",
                 "tags":["Weather"," weather ","Home"]}
                """);
        String id = created.read("$.data.id");
        assertThat(created.read("$.data.title", String.class)).isEqualTo("Monsoon");
        assertThat(created.read("$.data.body", String.class)).isEqualTo("Rain on tin\n\nroofs again");
        assertThat(created.read("$.data.status", String.class)).isEqualTo("DRAFT");
        assertThat(created.read("$.data.tags", List.class)).containsExactly("weather", "home");
        assertThat(created.read("$.data.wordCount", Integer.class)).isEqualTo(5);
        assertThat(created.read("$.data.lineCount", Integer.class)).isEqualTo(2);
        long revision = created.read("$.data.revision", Long.class);

        perform(get("/api/v1/poems/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Monsoon"));

        DocumentContext updated = json(perform(put("/api/v1/poems/" + id)
                .content(update("Monsoon", "Rain on tin roofs", revision)))
                .andExpect(status().isOk()));
        assertThat(updated.read("$.data.revision", Long.class)).isEqualTo(revision + 1);

        perform(delete("/api/v1/poems/" + id)).andExpect(status().isNoContent());
        perform(get("/api/v1/poems?q=Monsoon"))
                .andExpect(jsonPath("$.data.items[*].id", not(hasItem(id))));
        perform(get("/api/v1/poems?trashed=true"))
                .andExpect(jsonPath("$.data.items[*].id", hasItem(id)));
        perform(put("/api/v1/poems/" + id).content(update("x", "y", revision + 2)))
                .andExpect(status().isNotFound());

        perform(post("/api/v1/poems/" + id + "/restore"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedAt").doesNotExist());

        perform(delete("/api/v1/poems/" + id + "?permanent=true"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        perform(delete("/api/v1/poems/" + id)).andExpect(status().isNoContent());
        perform(delete("/api/v1/poems/" + id + "?permanent=true")).andExpect(status().isNoContent());
        perform(get("/api/v1/poems/" + id)).andExpect(status().isNotFound());
        perform(get("/api/v1/poems/" + id + "/versions")).andExpect(status().isNotFound());
    }

    @Test
    void kindsAreKeptFilteredAndLeftAloneByUpdatesWithoutOne() throws Exception {
        String poemId = create("{\"title\":\"" + marker + " poem\",\"body\":\"a line\"}").read("$.data.id");
        DocumentContext story = create("{\"title\":\"" + marker + " story\",\"body\":\"Once.\",\"kind\":\"STORY\"}");
        String storyId = story.read("$.data.id");
        assertThat(story.read("$.data.kind", String.class)).isEqualTo("STORY");
        // Saved before kinds existed: no kind stored, read as a poem.
        String userId = poemRepository.findById(poemId).orElseThrow().getUserId();
        Poem legacy = poemRepository.save(new Poem(userId,
                new PoemContent(marker + " legacy", "old", "en", PoemStatus.DRAFT, List.of()), Instant.now()));

        perform(get("/api/v1/poems/" + legacy.getId())).andExpect(jsonPath("$.data.kind").value("POEM"));
        perform(get("/api/v1/poems?kind=POEM&q=" + marker))
                .andExpect(jsonPath("$.data.items[*].id", containsInAnyOrder(poemId, legacy.getId())));
        perform(get("/api/v1/poems?kind=STORY&q=" + marker))
                .andExpect(jsonPath("$.data.items[*].id", contains(storyId)))
                .andExpect(jsonPath("$.data.items[0].kind").value("STORY"));

        long revision = story.read("$.data.revision", Long.class);
        perform(put("/api/v1/poems/" + storyId).content(update(marker + " story", "Once upon.", revision)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("STORY"));
        perform(put("/api/v1/poems/" + storyId).content("""
                {"title":"t","body":"b","status":"DRAFT","tags":[],"expectedRevision":%d,"kind":"ESSAY"}
                """.formatted(revision + 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("ESSAY"));
    }

    @Test
    void staleRevisionIsRejectedAndTheRejectedTextIsKept() throws Exception {
        DocumentContext created = create("{\"title\":\"Tide\",\"body\":\"first\"}");
        String id = created.read("$.data.id");
        long base = created.read("$.data.revision", Long.class);

        perform(put("/api/v1/poems/" + id).content(update("Tide", "from laptop", base)))
                .andExpect(status().isOk());

        perform(put("/api/v1/poems/" + id).content(update("Tide", "from phone", base)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REVISION_CONFLICT"));

        perform(get("/api/v1/poems/" + id)).andExpect(jsonPath("$.data.body").value("from laptop"));
        perform(get("/api/v1/poems/" + id + "/versions"))
                .andExpect(jsonPath("$.data.items[0].kind").value("CONFLICT"))
                .andExpect(jsonPath("$.data.items[0].excerpt").value("from phone"))
                .andExpect(jsonPath("$.data.items[0].revision").value((int) base));
    }

    @Test
    void editsSaveVersionsThatCanBeRestored() throws Exception {
        DocumentContext created = create("{\"title\":\"Kite\",\"body\":\"one\"}");
        String id = created.read("$.data.id");
        long revision = created.read("$.data.revision", Long.class);

        revision = json(perform(put("/api/v1/poems/" + id).content(update("Kite", "two", revision))))
                .read("$.data.revision", Long.class);

        DocumentContext manual = json(perform(post("/api/v1/poems/" + id + "/versions")
                .content("{\"label\":\" before the big rewrite \"}"))
                .andExpect(status().isCreated()));
        assertThat(manual.read("$.data.label", String.class)).isEqualTo("before the big rewrite");
        assertThat(manual.read("$.data.body", String.class)).isEqualTo("two");

        // Metadata-only changes do not create versions.
        revision = json(perform(put("/api/v1/poems/" + id).content("""
                {"title":"Kite","body":"two","status":"REVISING","tags":["sky"],"expectedRevision":%d}
                """.formatted(revision)))).read("$.data.revision", Long.class);

        DocumentContext versions = json(perform(get("/api/v1/poems/" + id + "/versions")).andExpect(status().isOk()));
        assertThat(versions.read("$.data.items[*].kind", List.class)).containsExactly("MANUAL", "AUTO");
        String autoId = versions.read("$.data.items[1].id");

        perform(get("/api/v1/poems/" + id + "/versions/" + autoId))
                .andExpect(jsonPath("$.data.body").value("one"));

        perform(post("/api/v1/poems/" + id + "/versions/" + autoId + "/restore")
                        .content("{\"expectedRevision\":" + (revision - 1) + "}"))
                .andExpect(status().isConflict());

        perform(post("/api/v1/poems/" + id + "/versions/" + autoId + "/restore")
                        .content("{\"expectedRevision\":" + revision + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.body").value("one"))
                .andExpect(jsonPath("$.data.status").value("REVISING"))
                .andExpect(jsonPath("$.data.revision").value((int) revision + 1));

        // "two" was already saved as the manual version, so no BEFORE_RESTORE duplicate.
        perform(get("/api/v1/poems/" + id + "/versions"))
                .andExpect(jsonPath("$.data.totalItems").value(2));
    }

    @Test
    void restoringKeepsUnsavedTextAsBeforeRestore() throws Exception {
        DocumentContext created = create("{\"title\":\"Ash\",\"body\":\"alpha\"}");
        String id = created.read("$.data.id");
        long revision = created.read("$.data.revision", Long.class);
        revision = json(perform(put("/api/v1/poems/" + id).content(update("Ash", "beta", revision))))
                .read("$.data.revision", Long.class);
        String alphaId = json(perform(get("/api/v1/poems/" + id + "/versions"))).read("$.data.items[0].id");

        perform(post("/api/v1/poems/" + id + "/versions/" + alphaId + "/restore")
                        .content("{\"expectedRevision\":" + revision + "}"))
                .andExpect(jsonPath("$.data.body").value("alpha"));

        perform(get("/api/v1/poems/" + id + "/versions"))
                .andExpect(jsonPath("$.data.items[*].kind", contains("BEFORE_RESTORE", "AUTO")))
                .andExpect(jsonPath("$.data.items[0].excerpt").value("beta"));
    }

    @Test
    void searchAndFiltersWorkAcrossScripts() throws Exception {
        create("""
                {"title":"%s Morning","body":"Light on the WATER","status":"FINISHED","tags":["%s-sea"]}
                """.formatted(marker, marker));
        create("""
                {"title":"%s સવાર","body":"દરિયો (શાંત) છે","language":"gu","tags":["%s-sea","%s-gu"]}
                """.formatted(marker, marker, marker));
        create("{\"title\":\"%s Night\",\"body\":\"dark\"}".formatted(marker));

        perform(get("/api/v1/poems").param("q", marker))
                .andExpect(jsonPath("$.data.totalItems").value(3));
        perform(get("/api/v1/poems").param("q", marker + " morning"))
                .andExpect(jsonPath("$.data.items[*].title", contains(marker + " Morning")));
        perform(get("/api/v1/poems").param("q", "water").param("tag", marker + "-sea"))
                .andExpect(jsonPath("$.data.totalItems").value(1));
        perform(get("/api/v1/poems").param("q", "(શાંત)"))
                .andExpect(jsonPath("$.data.items[*].title", hasItem(marker + " સવાર")));
        perform(get("/api/v1/poems").param("tag", marker + "-sea").param("language", "gu"))
                .andExpect(jsonPath("$.data.items[*].title", contains(marker + " સવાર")));
        perform(get("/api/v1/poems").param("q", marker).param("status", "FINISHED"))
                .andExpect(jsonPath("$.data.items[*].title", contains(marker + " Morning")));
        perform(get("/api/v1/poems").param("q", marker).param("sort", "title").param("size", "2"))
                .andExpect(jsonPath("$.data.items[*].title", contains(marker + " Morning", marker + " Night")))
                .andExpect(jsonPath("$.data.totalPages").value(2));
        perform(get("/api/v1/poems").param("q", marker).param("sort", "title").param("page", "1").param("size", "2"))
                .andExpect(jsonPath("$.data.items[*].title", contains(marker + " સવાર")));

        perform(get("/api/v1/poems/tags"))
                .andExpect(jsonPath("$.data", hasItems(marker + "-gu", marker + "-sea")));
    }

    @Test
    void summariesShowTheOpeningLines() throws Exception {
        create("{\"title\":\"%s\",\"body\":\"\\n  one\\n\\ntwo\\nthree\\nfour\"}".formatted(marker));
        perform(get("/api/v1/poems").param("q", marker))
                .andExpect(jsonPath("$.data.items[0].excerpt").value("one\ntwo\nthree"))
                .andExpect(jsonPath("$.data.items[0].body").doesNotExist());
    }

    @Test
    void anotherUsersPoemIsNotFound() throws Exception {
        Poem foreign = poemRepository.save(new Poem("someone-else",
                new PoemContent(marker, "not yours", null, PoemStatus.DRAFT, List.of()), Instant.now()));

        perform(get("/api/v1/poems/" + foreign.getId())).andExpect(status().isNotFound());
        perform(get("/api/v1/poems/" + foreign.getId() + "/versions")).andExpect(status().isNotFound());
        perform(put("/api/v1/poems/" + foreign.getId()).content(update("x", "y", 0)))
                .andExpect(status().isNotFound());
        perform(delete("/api/v1/poems/" + foreign.getId())).andExpect(status().isNotFound());
        perform(get("/api/v1/poems").param("q", marker)).andExpect(jsonPath("$.data.totalItems").value(0));
    }

    @Test
    void invalidInputIsRejected() throws Exception {
        perform(post("/api/v1/poems").content("{\"language\":\"English\",\"tags\":[\"\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.details[*].field", containsInAnyOrder("language", "tags[0]")));

        String id = create("{}").read("$.data.id");
        perform(put("/api/v1/poems/" + id).content("{\"title\":\"t\",\"body\":\"b\",\"status\":\"DRAFT\",\"tags\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("expectedRevision"));

        perform(get("/api/v1/poems").param("sort", "random"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        perform(get("/api/v1/poems").param("status", "LOST"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("MALFORMED_REQUEST"));
        perform(get("/api/v1/poems").param("size", "500")).andExpect(status().isBadRequest());
    }

    @Test
    void exportsAPoemAsTextOrMarkdown() throws Exception {
        String id = create("""
                {"title":"ख़ुद को खोकर","body":"ख़ुद को खोकर\\nतुझे पाया","language":"hi","tags":["%s"]}
                """.formatted(marker)).read("$.data.id");

        var text = perform(get("/api/v1/poems/" + id + "/export").param("format", "txt"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/plain;charset=UTF-8"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse();
        assertThat(text.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .isEqualTo("ख़ुद को खोकर\n\nख़ुद को खोकर\nतुझे पाया\n");
        assertThat(text.getHeader("Content-Disposition"))
                .startsWith("attachment; filename=")
                .contains("filename*=UTF-8''%E0%A4%96");

        var markdown = perform(get("/api/v1/poems/" + id + "/export"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/markdown;charset=UTF-8"))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(markdown).startsWith("---\ntitle: \"ख़ुद को खोकर\"\n").contains("language: hi\n");

        perform(get("/api/v1/poems/" + id + "/export").param("tz", "Mars/Olympus"))
                .andExpect(status().isBadRequest());
        perform(get("/api/v1/poems/" + id + "/export").param("tz", "Asia/Kolkata")).andExpect(status().isOk());
        perform(get("/api/v1/poems/" + id + "/export").param("format", "pdf"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        perform(get("/api/v1/poems/nope/export")).andExpect(status().isNotFound());
    }

    @Test
    void exportsTheLibraryWithoutTheTrash() throws Exception {
        create("{\"title\":\"%s kept\",\"body\":\"stays\"}".formatted(marker));
        String trashed = create("{\"title\":\"%s binned\",\"body\":\"gone\"}".formatted(marker)).read("$.data.id");
        perform(delete("/api/v1/poems/" + trashed)).andExpect(status().isNoContent());

        byte[] zip = perform(get("/api/v1/poems/export").param("format", "txt"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/zip"))
                .andReturn().getResponse().getContentAsByteArray();

        List<String> names = new java.util.ArrayList<>();
        try (var in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                names.add(entry.getName());
            }
        }
        assertThat(names).anyMatch(name -> name.endsWith(" " + marker + "-kept.txt"));
        assertThat(names).noneMatch(name -> name.contains(marker + "-binned"));
    }

    @Test
    void mutationsNeedTheCsrfToken() throws Exception {
        mvc.perform(post("/api/v1/poems").cookie(owner.session())
                        .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_INVALID"));
    }
}
