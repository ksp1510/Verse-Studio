package com.versestudio.design.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.design.domain.Design;
import com.versestudio.design.domain.DesignStyle;
import com.versestudio.design.infrastructure.DesignRepository;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Designs and the brand kit (ADR 0008 §3). */
class DesignIT extends IntegrationTest {

    @Autowired
    private DesignRepository designRepository;
    @Autowired
    private JsonMapper mapper;

    private Session owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.15." + (int) (Math.random() * 200 + 1));
    }

    @AfterEach
    void resetBrand() throws Exception {
        perform(put("/api/v1/design/brand").content("{}"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(String title) throws Exception {
        return json(perform(post("/api/v1/poems").content(mapper.writeValueAsString(Map.of(
                "title", title, "body", "one\ntwo\n\nthree", "language", "en"))))
                .andExpect(status().isCreated())).read("$.data.id");
    }

    private static Map<String, Object> style() {
        Map<String, Object> style = new LinkedHashMap<>();
        style.put("font", "DISPLAY");
        style.put("textScale", 1.2);
        style.put("lineHeight", 1.6);
        style.put("align", "LEFT");
        style.put("background", List.of("#101820", "#2A3B4C"));
        style.put("textColor", "#F5F0E6");
        style.put("accentColor", "#d98c6e");
        style.put("frame", "LINE");
        style.put("showTitle", false);
        style.put("showSignature", true);
        return style;
    }

    private Map<String, Object> update(String name, Map<String, Object> style, List<Integer> lines, long revision) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("format", "STORY");
        body.put("template", "NIGHT");
        body.put("style", style);
        body.put("lines", lines);
        body.put("expectedRevision", revision);
        return body;
    }

    @Test
    void createsFromThePoemAndTheBrandKitThenSavesChanges() throws Exception {
        perform(put("/api/v1/design/brand").content(mapper.writeValueAsString(Map.of(
                "signature", "  — Kishan ", "palette", List.of("#AA0000", "#aa0000", "#123456"), "font", "HAND", "template", "DUSK"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.signature").value("— Kishan"))
                .andExpect(jsonPath("$.data.palette.length()").value(2));
        String poemId = poem("Monsoon");

        DocumentContext made = json(perform(post("/api/v1/design/designs").content("{\"poemId\":\"" + poemId + "\"}"))
                .andExpect(status().isCreated()));
        assertThat(made.read("$.data.name", String.class)).isEqualTo("Monsoon");
        assertThat(made.read("$.data.format", String.class)).isEqualTo("PORTRAIT");
        assertThat(made.read("$.data.template", String.class)).isEqualTo("DUSK");
        assertThat(made.read("$.data.style.font", String.class)).isEqualTo("HAND");
        assertThat(made.read("$.data.lines", List.class)).isNull();
        String id = made.read("$.data.id");

        perform(put("/api/v1/design/designs/" + id).content(mapper.writeValueAsString(
                update("For the feed", style(), List.of(3, 0, 0), 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.revision").value(1))
                .andExpect(jsonPath("$.data.lines.length()").value(2))
                .andExpect(jsonPath("$.data.lines[0]").value(0))
                .andExpect(jsonPath("$.data.style.background[1]").value("#2a3b4c"))
                .andExpect(jsonPath("$.data.style.textColor").value("#f5f0e6"));

        // A stale revision is refused.
        perform(put("/api/v1/design/designs/" + id).content(mapper.writeValueAsString(update("x", style(), null, 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REVISION_CONFLICT"));

        perform(get("/api/v1/design/designs?poemId=" + poemId))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("For the feed"));

        // A carousel stays one when an older client saves without saying.
        Map<String, Object> carousel = update("For the feed", style(), null, 1);
        carousel.put("carousel", true);
        perform(put("/api/v1/design/designs/" + id).content(mapper.writeValueAsString(carousel)))
                .andExpect(jsonPath("$.data.carousel").value(true));
        perform(put("/api/v1/design/designs/" + id).content(mapper.writeValueAsString(update("Again", style(), null, 2))))
                .andExpect(jsonPath("$.data.carousel").value(true));
        perform(post("/api/v1/design/designs/" + id + "/duplicate"))
                .andExpect(jsonPath("$.data.carousel").value(true));
    }

    @Test
    void rejectsBadStyles() throws Exception {
        String poemId = poem("Bad");
        String id = json(perform(post("/api/v1/design/designs").content("{\"poemId\":\"" + poemId + "\"}"))).read("$.data.id");
        for (var change : List.<Map.Entry<String, Object>>of(
                Map.entry("textColor", "red"),
                Map.entry("background", List.of()),
                Map.entry("background", List.of("#000000", "#111111", "#222222")),
                Map.entry("textScale", 3.0),
                Map.entry("lineHeight", 0.5),
                Map.entry("font", "COMIC"))) {
            Map<String, Object> style = style();
            style.put(change.getKey(), change.getValue());
            perform(put("/api/v1/design/designs/" + id).content(mapper.writeValueAsString(update("x", style, null, 0))))
                    .andExpect(status().isBadRequest());
        }
        perform(put("/api/v1/design/brand").content("{\"palette\":[\"#1\",\"#2\"]}")).andExpect(status().isBadRequest());
    }

    @Test
    void duplicatesDeletesAndFollowsThePoem() throws Exception {
        String poemId = poem("Keep");
        String id = json(perform(post("/api/v1/design/designs").content(
                "{\"poemId\":\"" + poemId + "\",\"name\":\"Square one\",\"format\":\"SQUARE\"}"))).read("$.data.id");
        DocumentContext copy = json(perform(post("/api/v1/design/designs/" + id + "/duplicate")).andExpect(status().isCreated()));
        assertThat(copy.read("$.data.name", String.class)).isEqualTo("Square one (copy)");
        assertThat(copy.read("$.data.format", String.class)).isEqualTo("SQUARE");

        perform(delete("/api/v1/design/designs/" + id)).andExpect(status().isNoContent());
        perform(get("/api/v1/design/designs/" + id)).andExpect(status().isNotFound());

        // A trashed poem can't get a new design; deleting it for good deletes its designs.
        perform(delete("/api/v1/poems/" + poemId)).andExpect(status().isNoContent());
        perform(post("/api/v1/design/designs").content("{\"poemId\":\"" + poemId + "\"}")).andExpect(status().isNotFound());
        perform(delete("/api/v1/poems/" + poemId + "?permanent=true")).andExpect(status().isNoContent());
        assertThat(designRepository.findAll()).noneMatch(d -> poemId.equals(d.getPoemId()));
    }

    @Test
    void anotherWritersDesignOrPoemIsNotFound() throws Exception {
        Design foreign = designRepository.save(new Design("someone-else", "p", "Theirs", Design.Format.SQUARE, "PAPER",
                DesignStyle.paper(), null));
        perform(get("/api/v1/design/designs/" + foreign.getId())).andExpect(status().isNotFound());
        perform(delete("/api/v1/design/designs/" + foreign.getId())).andExpect(status().isNotFound());
        perform(post("/api/v1/design/designs/" + foreign.getId() + "/duplicate")).andExpect(status().isNotFound());
        perform(post("/api/v1/design/designs").content("{\"poemId\":\"nope\"}")).andExpect(status().isNotFound());
        perform(get("/api/v1/design/designs")).andExpect(jsonPath("$.data[?(@.name == 'Theirs')]").isEmpty());
    }

    @Test
    void needsSigningIn() throws Exception {
        mvc.perform(get("/api/v1/design/designs")).andExpect(status().isUnauthorized());
    }
}
