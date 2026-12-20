package com.versestudio.design.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.ai.application.FakeAiProvider;
import com.versestudio.ai.application.FakeImageProvider;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.design.domain.Design;
import com.versestudio.design.infrastructure.DesignRepository;
import com.versestudio.support.IntegrationTest;
import java.awt.Color;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Generated design backgrounds: OpenAI writes the prompt, the image model paints, GridFS keeps it. */
class BackgroundIT extends IntegrationTest {

    private static final String PROMPT_REPLY = """
            {"prompt":"Ink wash of a tin roof under monsoon cloud, deep indigo.","reason":"The roof carries the rain."}
            """;

    @Autowired
    private FakeAiProvider ai;

    @Autowired
    private FakeImageProvider images;

    @Autowired
    private DesignRepository repository;

    private Session owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.16." + (int) (Math.random() * 200 + 1));
        ai.reset();
        images.reset();
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(boolean aiExcluded) throws Exception {
        return json(perform(post("/api/v1/poems").content("""
                {"title":"Monsoon","body":"rain on the tin roof\\nall night","language":"en","aiExcluded":%s}
                """.formatted(aiExcluded))).andExpect(status().isCreated())).read("$.data.id");
    }

    private String design(String poemId) throws Exception {
        return json(perform(post("/api/v1/design/designs").content("{\"poemId\":\"" + poemId + "\",\"format\":\"STORY\"}"))
                .andExpect(status().isCreated())).read("$.data.id");
    }

    private DocumentContext generate(String designId, String body) throws Exception {
        ai.reply(PROMPT_REPLY);
        return json(perform(post("/api/v1/design/designs/" + designId + "/background").content(body))
                .andExpect(status().isOk()));
    }

    @Test
    void paintsKeepsAndServesTheBackgroundWithReadableText() throws Exception {
        String designId = design(poem(false));
        DocumentContext made = generate(designId, "{\"idea\":\"something with paper boats\"}");

        String imageId = made.read("$.data.backgroundImage.imageId");
        assertThat(made.read("$.data.backgroundImage.reason", String.class)).isEqualTo("The roof carries the rain.");
        assertThat(made.read("$.data.backgroundImage.idea", String.class)).isEqualTo("something with paper boats");
        // A dark picture: light text over a black scrim.
        assertThat(made.read("$.data.style.textColor", String.class)).isEqualTo("#f7f3ec");
        assertThat(made.read("$.data.backgroundImage.scrimColor", String.class)).isEqualTo("#000000");

        var painted = images.received().getFirst();
        assertThat(painted.aspectRatio()).isEqualTo("9:16");
        assertThat(painted.prompt()).startsWith("Ink wash of a tin roof").contains("No text, letters");
        assertThat(painted.prompt()).doesNotContain("all night");
        var asked = ai.received().getFirst().request();
        assertThat(asked.responseSchema().name()).isEqualTo("design_background");
        assertThat(asked.input().getFirst().toString()).contains("paper boats").contains("all night");

        perform(get("/api/v1/design/backgrounds/" + imageId))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));

        perform(put("/api/v1/design/designs/" + designId + "/background").content("{\"scrimOpacity\":0.5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.backgroundImage.scrimOpacity").value(0.5));
        perform(put("/api/v1/design/designs/" + designId + "/background").content("{\"scrimOpacity\":2}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void replacingDuplicatingAndDeletingLookAfterTheStoredPictures() throws Exception {
        String designId = design(poem(false));
        String first = generate(designId, "{}").read("$.data.backgroundImage.imageId");
        images.paint(new Color(245, 240, 230));
        DocumentContext again = generate(designId, "{}");
        String second = again.read("$.data.backgroundImage.imageId");
        assertThat(again.read("$.data.style.textColor", String.class)).isEqualTo("#1a1a1a");
        perform(get("/api/v1/design/backgrounds/" + first)).andExpect(status().isNotFound());

        String copyId = json(perform(post("/api/v1/design/designs/" + designId + "/duplicate"))
                .andExpect(status().isCreated())).read("$.data.id");
        String copied = json(perform(get("/api/v1/design/designs/" + copyId))).read("$.data.backgroundImage.imageId");
        assertThat(copied).isNotEqualTo(second);

        perform(delete("/api/v1/design/designs/" + designId)).andExpect(status().isNoContent());
        perform(get("/api/v1/design/backgrounds/" + second)).andExpect(status().isNotFound());
        perform(get("/api/v1/design/backgrounds/" + copied)).andExpect(status().isOk());

        // The copy's light picture gave it dark text; on the dark picture's twin, removing it must keep text readable.
        images.paint(new Color(20, 30, 60));
        generate(copyId, "{}");
        perform(delete("/api/v1/design/designs/" + copyId + "/background"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.backgroundImage").doesNotExist())
                .andExpect(jsonPath("$.data.style.textColor").value("#1a1a1a"));
    }

    @Test
    void anEditWhilePaintingIsKeptAndThePictureStillLands() throws Exception {
        String designId = design(poem(false));
        images.whilePainting(() -> {
            Design latest = repository.findById(designId).orElseThrow();
            latest.update("Renamed meanwhile", latest.getFormat(), latest.getTemplate(), latest.getStyle(),
                    latest.getLines());
            repository.save(latest);
        });
        DocumentContext made = generate(designId, "{}");
        assertThat(made.read("$.data.name", String.class)).isEqualTo("Renamed meanwhile");
        String imageId = made.read("$.data.backgroundImage.imageId");
        perform(get("/api/v1/design/backgrounds/" + imageId)).andExpect(status().isOk());
    }

    @Test
    void aPrivatePoemOrAFailedPictureKeepsNothing() throws Exception {
        String hidden = design(poem(true));
        perform(post("/api/v1/design/designs/" + hidden + "/background").content("{}"))
                .andExpect(status().isNotFound());
        assertThat(images.received()).isEmpty();

        String designId = design(poem(false));
        images.fail();
        ai.reply(PROMPT_REPLY);
        perform(post("/api/v1/design/designs/" + designId + "/background").content("{}"))
                .andExpect(jsonPath("$.error.code").value("AI_UNAVAILABLE"));
        perform(get("/api/v1/design/designs/" + designId)).andExpect(jsonPath("$.data.backgroundImage").doesNotExist());
    }

    @Test
    void aChosenStyleBecomesTheMediumAndIsKept() throws Exception {
        String designId = design(poem(false));
        DocumentContext made = generate(designId, "{\"style\":\"RISOGRAPH\"}");
        assertThat(made.read("$.data.backgroundImage.style", String.class)).isEqualTo("RISOGRAPH");
        assertThat(ai.received().getFirst().request().input().getFirst().toString()).contains("risograph print");
        perform(post("/api/v1/design/designs/" + designId + "/background").content("{\"style\":\"CRAYON\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aFreeTierKeyIsExplainedToTheWriter() throws Exception {
        String designId = design(poem(false));
        images.refuse(new DomainException(ErrorCode.AI_IMAGES_REFUSED, "needs billing"));
        ai.reply(PROMPT_REPLY);
        perform(post("/api/v1/design/designs/" + designId + "/background").content("{}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("AI_IMAGES_REFUSED"))
                .andExpect(jsonPath("$.error.message").value("needs billing"));
    }

    @Test
    void anotherWritersPictureIsNotFound() throws Exception {
        perform(get("/api/v1/design/backgrounds/000000000000000000000000")).andExpect(status().isNotFound());
        perform(get("/api/v1/design/backgrounds/not-an-id")).andExpect(status().isNotFound());
    }
}
