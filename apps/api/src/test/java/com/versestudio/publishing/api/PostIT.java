package com.versestudio.publishing.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.publishing.domain.Post;
import com.versestudio.publishing.infrastructure.PostRepository;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Posts prepared for Instagram (ADR 0009 §1). */
class PostIT extends IntegrationTest {

    @Autowired
    private PostRepository postRepository;
    @Autowired
    private JsonMapper mapper;

    private Session owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.16." + (int) (Math.random() * 200 + 1));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(String title) throws Exception {
        return json(perform(post("/api/v1/poems").content(mapper.writeValueAsString(Map.of(
                "title", title, "body", "one\ntwo", "language", "en"))))
                .andExpect(status().isCreated())).read("$.data.id");
    }

    private String design(String poemId) throws Exception {
        return json(perform(post("/api/v1/design/designs").content("{\"poemId\":\"" + poemId + "\"}"))
                .andExpect(status().isCreated())).read("$.data.id");
    }

    private DocumentContext create(String poemId, String designId, String scheduledAt) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("poemId", poemId);
        body.put("designId", designId);
        body.put("scheduledAt", scheduledAt);
        return json(perform(post("/api/v1/publishing/posts").content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated()));
    }

    private ResultActions edit(String id, String designId, String caption, List<String> tags, String scheduledAt,
                               long revision) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("designId", designId);
        body.put("kind", "FEED");
        body.put("caption", caption);
        body.put("hashtags", tags);
        body.put("altText", "Text: one, two");
        body.put("scheduledAt", scheduledAt);
        body.put("expectedRevision", revision);
        return perform(put("/api/v1/publishing/posts/" + id).content(mapper.writeValueAsString(body)));
    }

    @Test
    void eachCarouselSlideKeepsItsOwnAltText() throws Exception {
        String poemId = poem("Monsoon");
        String designId = design(poemId);
        String id = create(poemId, designId, null).read("$.data.id");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("designId", designId);
        body.put("kind", "FEED");
        body.put("caption", "Rain.");
        body.put("hashtags", List.of());
        body.put("altText", "Slide one");
        body.put("expectedRevision", 0);
        body.put("slideAltTexts", List.of(" Slide two ", "", "Slide four", "", ""));
        perform(put("/api/v1/publishing/posts/" + id).content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slideAltTexts.length()").value(3))
                .andExpect(jsonPath("$.data.slideAltTexts[0]").value("Slide two"))
                .andExpect(jsonPath("$.data.slideAltTexts[2]").value("Slide four"));
        perform(post("/api/v1/publishing/posts/" + id + "/approve")).andExpect(status().isOk());

        // An older client saving without them keeps them, and the approval.
        body.remove("slideAltTexts");
        body.put("expectedRevision", 2);
        perform(put("/api/v1/publishing/posts/" + id).content(mapper.writeValueAsString(body)))
                .andExpect(jsonPath("$.data.slideAltTexts.length()").value(3))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        // Changing one is a change to what's posted.
        body.put("slideAltTexts", List.of("Slide two, again"));
        body.put("expectedRevision", 3);
        perform(put("/api/v1/publishing/posts/" + id).content(mapper.writeValueAsString(body)))
                .andExpect(jsonPath("$.data.status").value("DRAFT"));
        body.put("slideAltTexts", java.util.Collections.nCopies(20, "x"));
        body.put("expectedRevision", 4);
        perform(put("/api/v1/publishing/posts/" + id).content(mapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aPostGoesFromDraftToApprovedToPosted() throws Exception {
        String poemId = poem("Monsoon");
        String designId = design(poemId);
        DocumentContext made = create(poemId, null, "2026-12-12T13:30:00Z");
        String id = made.read("$.data.id");
        assertThat(made.read("$.data.status", String.class)).isEqualTo("DRAFT");
        assertThat(made.read("$.data.kind", String.class)).isEqualTo("FEED");

        // Approving needs a caption and an image.
        perform(post("/api/v1/publishing/posts/" + id + "/approve")).andExpect(status().isBadRequest());
        DocumentContext edited = json(edit(id, designId, "  Rain, all night. ", List.of("#poetry", "Poetry", "કવિતા", "hindi_kavita"),
                "2026-12-12T13:30:00Z", 0).andExpect(status().isOk()));
        assertThat(edited.read("$.data.caption", String.class)).isEqualTo("Rain, all night.");
        assertThat(edited.read("$.data.hashtags", List.class)).containsExactly("poetry", "કવિતા", "hindi_kavita");
        perform(post("/api/v1/publishing/posts/" + id + "/approve"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));

        // A new date keeps the approval; a new caption doesn't.
        edit(id, designId, "Rain, all night.", List.of("poetry", "કવિતા", "hindi_kavita"), "2026-12-13T13:30:00Z", 2)
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        edit(id, designId, "Rain, all week.", List.of("poetry"), "2026-12-13T13:30:00Z", 3)
                .andExpect(jsonPath("$.data.status").value("DRAFT"));
        edit(id, designId, "Rain, all week.", List.of("poetry"), null, 3)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REVISION_CONFLICT"));

        // Posted: a link must be Instagram's; then the post is closed until reopened.
        perform(post("/api/v1/publishing/posts/" + id + "/posted").content("{\"postUrl\":\"https://example.com/p/1\"}"))
                .andExpect(status().isBadRequest());
        perform(post("/api/v1/publishing/posts/" + id + "/posted").content("{\"postUrl\":\"https://www.instagram.com/p/Abc123/\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("POSTED"))
                .andExpect(jsonPath("$.data.postUrl").value("https://www.instagram.com/p/Abc123/"))
                .andExpect(jsonPath("$.data.postedAt").isNotEmpty());
        edit(id, designId, "Changed", List.of(), null, 5)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("POST_CLOSED"));
        perform(post("/api/v1/publishing/posts/" + id + "/approve")).andExpect(jsonPath("$.error.code").value("POST_CLOSED"));
        perform(post("/api/v1/publishing/posts/" + id + "/reopen"))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.postUrl").doesNotExist());
    }

    @Test
    void instagramsLimitsAreKept() throws Exception {
        String poemId = poem("Limits");
        String id = create(poemId, null, null).read("$.data.id");
        edit(id, null, "ok", List.of("no-dashes"), null, 0).andExpect(status().isBadRequest());
        List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < 31; i++) {
            many.add("tag" + i);
        }
        edit(id, null, "ok", many, null, 0).andExpect(status().isBadRequest());
        // 2,200 with the hashtags: "#a" plus a blank line makes 2,192 + 4 + 4 too long.
        String caption = String.join("", Collections.nCopies(2_195, "x"));
        edit(id, null, caption, List.of("abc"), null, 0).andExpect(status().isBadRequest());
        // Code points, not UTF-16 units: 2,190 Gujarati letters fit.
        edit(id, null, String.join("", Collections.nCopies(2_190, "ક")), List.of("ab"), null, 0)
                .andExpect(status().isOk());
    }

    @Test
    void theImageMustBeADesignOfThePostsPoem() throws Exception {
        String poemId = poem("Own");
        String otherDesign = design(poem("Other"));
        perform(post("/api/v1/publishing/posts").content("{\"poemId\":\"" + poemId + "\",\"designId\":\"" + otherDesign + "\"}"))
                .andExpect(status().isBadRequest());
        String id = create(poemId, null, null).read("$.data.id");
        edit(id, otherDesign, "c", List.of(), null, 0).andExpect(status().isBadRequest());
        edit(id, "000000000000000000000000", "c", List.of(), null, 0).andExpect(status().isNotFound());
        perform(post("/api/v1/publishing/posts").content("{\"poemId\":\"000000000000000000000000\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theCalendarListsPostsInARange() throws Exception {
        String poemId = poem("Calendar");
        String inside = create(poemId, null, "2027-03-10T09:00:00Z").read("$.data.id");
        String outside = create(poemId, null, "2027-04-01T00:00:00Z").read("$.data.id");
        String undated = create(poemId, null, null).read("$.data.id");
        List<String> march = json(perform(get("/api/v1/publishing/posts?from=2027-03-01T00:00:00Z&to=2027-04-01T00:00:00Z")))
                .read("$.data[*].id");
        assertThat(march).contains(inside).doesNotContain(outside, undated);
        assertThat(json(perform(get("/api/v1/publishing/posts"))).read("$.data[*].id", List.class))
                .contains(inside, outside, undated);
    }

    @Test
    void deletingADesignOrAPoemReachesItsPosts() throws Exception {
        String poemId = poem("Deleted");
        String designId = design(poemId);
        String id = create(poemId, designId, null).read("$.data.id");
        edit(id, designId, "Caption", List.of(), null, 0).andExpect(status().isOk());
        perform(post("/api/v1/publishing/posts/" + id + "/approve")).andExpect(status().isOk());

        perform(delete("/api/v1/design/designs/" + designId)).andExpect(status().isNoContent());
        perform(get("/api/v1/publishing/posts/" + id))
                .andExpect(jsonPath("$.data.designId").doesNotExist())
                .andExpect(jsonPath("$.data.status").value("DRAFT"));

        perform(delete("/api/v1/poems/" + poemId)).andExpect(status().isNoContent());
        perform(post("/api/v1/publishing/posts").content("{\"poemId\":\"" + poemId + "\"}")).andExpect(status().isNotFound());
        perform(get("/api/v1/publishing/posts/" + id)).andExpect(status().isOk());
        perform(delete("/api/v1/poems/" + poemId + "?permanent=true")).andExpect(status().isNoContent());
        perform(get("/api/v1/publishing/posts/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void engagementIsRecordedForPostedPostsOnly() throws Exception {
        String id = create(poem("Engaged"), null, null).read("$.data.id");
        String url = "/api/v1/publishing/posts/" + id + "/engagement";
        perform(put(url).content("{\"likes\":10}")).andExpect(status().isBadRequest());
        perform(post("/api/v1/publishing/posts/" + id + "/posted")).andExpect(status().isOk());

        perform(put(url).content("{\"likes\":-1}")).andExpect(status().isBadRequest());
        perform(put(url).content("{\"likes\":120,\"comments\":8,\"saves\":15}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("POSTED"))
                .andExpect(jsonPath("$.data.engagement.likes").value(120))
                .andExpect(jsonPath("$.data.engagement.reach").doesNotExist())
                .andExpect(jsonPath("$.data.engagement.updatedAt").isNotEmpty());
        // Reopening keeps the numbers; empty numbers clear them.
        perform(post("/api/v1/publishing/posts/" + id + "/reopen")).andExpect(jsonPath("$.data.engagement.saves").value(15));
        perform(post("/api/v1/publishing/posts/" + id + "/posted")).andExpect(status().isOk());
        perform(put(url).content("{}")).andExpect(jsonPath("$.data.engagement").doesNotExist());
    }

    @Test
    void anotherWritersPostIsNotFound() throws Exception {
        Post foreign = postRepository.save(new Post("someone-else", "p", null, Post.Kind.FEED, null));
        perform(get("/api/v1/publishing/posts/" + foreign.getId())).andExpect(status().isNotFound());
        perform(delete("/api/v1/publishing/posts/" + foreign.getId())).andExpect(status().isNotFound());
        perform(post("/api/v1/publishing/posts/" + foreign.getId() + "/approve")).andExpect(status().isNotFound());
        postRepository.delete(foreign);
    }
}
