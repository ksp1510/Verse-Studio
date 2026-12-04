package com.versestudio.collections.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.collections.domain.Collection;
import com.versestudio.collections.infrastructure.CollectionRepository;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemContent;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.poems.infrastructure.PoemRepository;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Collections end to end: structure, ordering, revisions, ownership, manuscript export. */
class CollectionsIT extends IntegrationTest {

    @Autowired
    CollectionRepository collectionRepository;

    @Autowired
    PoemRepository poemRepository;

    private Session owner;

    @BeforeEach
    void signIn() throws Exception {
        owner = signIn("10.0.2." + (int) (Math.random() * 200 + 1));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(String title, String body) throws Exception {
        return json(perform(post("/api/v1/poems").content("""
                {"title":"%s","body":"%s","language":"en"}
                """.formatted(title, body))).andExpect(status().isCreated())).read("$.data.id");
    }

    private DocumentContext collection(String title) throws Exception {
        return json(perform(post("/api/v1/collections").content("""
                {"title":"%s","description":"For the monsoon"}
                """.formatted(title))).andExpect(status().isCreated()));
    }

    @Test
    void collectionsRequireASession() throws Exception {
        mvc.perform(get("/api/v1/collections")).andExpect(status().isUnauthorized());
    }

    @Test
    void buildsAManuscriptWithSectionsInOrder() throws Exception {
        String rain = poem("Rain", "Rain on tin");
        String wind = poem("Wind", "- wind\\nthrough doors");
        String untitled = poem("", "small hours");

        DocumentContext created = collection("  Monsoon Book ");
        String id = created.read("$.data.id");
        assertThat(created.read("$.data.title", String.class)).isEqualTo("Monsoon Book");
        assertThat(created.read("$.data.sections.length()", Integer.class)).isEqualTo(1);
        long revision = created.read("$.data.revision", Long.class);

        DocumentContext saved = json(perform(put("/api/v1/collections/" + id).content("""
                {"title":"Monsoon Book","description":"For the monsoon","expectedRevision":%d,
                 "sections":[{"title":"Before","poemIds":["%s","%s"]},{"title":"After","poemIds":["%s"]}]}
                """.formatted(revision, wind, rain, untitled))).andExpect(status().isOk()));
        assertThat(saved.read("$.data.sections[*].title", List.class)).containsExactly("Before", "After");
        assertThat(saved.read("$.data.sections[0].poems[*].title", List.class)).containsExactly("Wind", "Rain");
        assertThat(saved.read("$.data.sections[0].id", String.class)).isNotBlank();
        assertThat(saved.read("$.data.poemCount", Integer.class)).isEqualTo(3);

        // A stale revision is a conflict, not a silent overwrite.
        perform(put("/api/v1/collections/" + id).content("""
                {"title":"Old","expectedRevision":%d,"sections":[]}
                """.formatted(revision))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REVISION_CONFLICT"));

        perform(get("/api/v1/poems/" + rain + "/collections")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(id))
                .andExpect(jsonPath("$.data[0].title").value("Monsoon Book"));

        // Trashed poems stay in the collection (shown as trashed) but leave the manuscript.
        perform(delete("/api/v1/poems/" + rain)).andExpect(status().isNoContent());
        perform(get("/api/v1/collections/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[0].poems[1].deletedAt").isNotEmpty());

        perform(get("/api/v1/collections/" + id + "/manuscript")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[0].poems.length()").value(1))
                .andExpect(jsonPath("$.data.sections[0].poems[0].body").value("- wind\nthrough doors"))
                .andExpect(jsonPath("$.data.sections[1].title").value("After"));

        String markdown = perform(get("/api/v1/collections/" + id + "/export"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(markdown).isEqualTo("""
                ---
                title: "Monsoon Book"
                description: "For the monsoon"
                ---

                # Monsoon Book

                For the monsoon

                ## Before

                ### Wind

                \\- wind \s
                through doors

                ## After

                * * *

                small hours
                """);

        String text = perform(get("/api/v1/collections/" + id + "/export").param("format", "txt"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(text).isEqualTo("Monsoon Book\n\nFor the monsoon\n\n\nBefore\n\n\nWind\n\n- wind\nthrough doors"
                + "\n\n\nAfter\n\n\n* * *\n\nsmall hours\n");

        // Deleting a poem for good removes it from every collection.
        perform(delete("/api/v1/poems/" + rain).param("permanent", "true")).andExpect(status().isNoContent());
        perform(get("/api/v1/collections/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[0].poems.length()").value(1))
                .andExpect(jsonPath("$.data.poemCount").value(2));
        assertThat(collectionRepository.findById(id).orElseThrow().poemIds()).containsExactly(wind, untitled);
    }

    @Test
    void addsAndRemovesSinglePoems() throws Exception {
        String id = collection("Singles").read("$.data.id");
        String one = poem("One", "a");
        String two = poem("Two", "b");

        perform(put("/api/v1/collections/" + id + "/poems/" + one)).andExpect(status().isOk());
        perform(put("/api/v1/collections/" + id + "/poems/" + two)).andExpect(status().isOk());
        perform(put("/api/v1/collections/" + id + "/poems/" + one)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[0].poems[*].title").value(
                        org.hamcrest.Matchers.contains("One", "Two")));

        perform(delete("/api/v1/collections/" + id + "/poems/" + one)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.poemCount").value(1));

        perform(put("/api/v1/collections/" + id + "/poems/nope")).andExpect(status().isNotFound());
        perform(put("/api/v1/collections/" + id + "/poems/" + two).param("sectionId", "nope"))
                .andExpect(status().isOk()); // already in: unchanged
        perform(put("/api/v1/collections/" + id + "/poems/" + one).param("sectionId", "nope"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsDuplicatesAndOtherPeoplesPoems() throws Exception {
        DocumentContext created = collection("Strict");
        String id = created.read("$.data.id");
        long revision = created.read("$.data.revision", Long.class);
        String mine = poem("Mine", "a");
        Poem theirs = poemRepository.save(new Poem("someone-else",
                new PoemContent("Theirs", "b", "en", PoemStatus.DRAFT, List.of()), Instant.now()));

        perform(put("/api/v1/collections/" + id).content("""
                {"title":"Strict","expectedRevision":%d,"sections":[{"poemIds":["%s"]},{"poemIds":["%s"]}]}
                """.formatted(revision, mine, mine))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        perform(put("/api/v1/collections/" + id).content("""
                {"title":"Strict","expectedRevision":%d,"sections":[{"poemIds":["%s"]}]}
                """.formatted(revision, theirs.getId()))).andExpect(status().isBadRequest());
        perform(put("/api/v1/collections/" + id + "/poems/" + theirs.getId())).andExpect(status().isNotFound());

        Collection foreign = collectionRepository.save(new Collection("someone-else", "Theirs", "",
                List.of(new Collection.Section("s", "", List.of()))));
        perform(get("/api/v1/collections/" + foreign.getId())).andExpect(status().isNotFound());
        perform(delete("/api/v1/collections/" + foreign.getId())).andExpect(status().isNotFound());
        perform(get("/api/v1/collections")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].id").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.hasItem(foreign.getId()))));

        perform(delete("/api/v1/collections/" + id)).andExpect(status().isNoContent());
        perform(get("/api/v1/collections/" + id)).andExpect(status().isNotFound());
        perform(get("/api/v1/poems/" + mine)).andExpect(status().isOk()); // poems are kept
    }
}
