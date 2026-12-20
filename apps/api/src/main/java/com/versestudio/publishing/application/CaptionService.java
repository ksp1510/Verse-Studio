package com.versestudio.publishing.application;

import com.versestudio.ai.application.AiCall;
import com.versestudio.ai.application.AiGateway;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiRequest;
import com.versestudio.ai.application.AiStreamListener;
import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.ModelTier;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.design.application.DesignService;
import com.versestudio.design.domain.Design;
import com.versestudio.memory.application.CompanionAccess;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.domain.PoemKind;
import com.versestudio.publishing.domain.Post;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Suggest a caption (ADR 0009 §2): the everyday model drafts an Instagram caption and
 * hashtags; the answer is cleaned to Instagram's rules. Nothing is stored.
 */
@Service
public class CaptionService {

    static final int MAX_SUGGESTED_HASHTAGS = 20;

    public record Suggestion(String caption, List<String> hashtags) {
    }

    record Reply(String caption, List<String> hashtags) {
    }

    private final PoetryQueryService poems;
    private final DesignService designs;
    private final CompanionAccess companion;
    private final AiGateway gateway;
    private final JsonMapper json;
    private final String instructions;
    private final AiRequest.ResponseSchema schema;

    public CaptionService(PoetryQueryService poems, DesignService designs, CompanionAccess companion,
                          AiGateway gateway, JsonMapper json) {
        this.poems = poems;
        this.designs = designs;
        this.companion = companion;
        this.gateway = gateway;
        this.json = json;
        this.instructions = resource("publishing/caption.md");
        this.schema = new AiRequest.ResponseSchema("instagram_caption",
                json.readValue(resource("publishing/caption.schema.json"), new TypeReference<Map<String, Object>>() { }));
    }

    public Suggestion suggest(String userId, String poemId, String designId, Post.Kind kind) {
        if (!companion.allows(userId)) {
            throw new DomainException(ErrorCode.AI_DISABLED,
                    "The companion is switched off. Turn it on in Settings → Preferences.");
        }
        var poem = poems.find(userId, poemId).orElseThrow(() -> new ResourceNotFoundException("Poem"));
        Map<String, Object> sent = new LinkedHashMap<>();
        sent.put("kind", kind == Post.Kind.STORY ? "story" : "feed post");
        sent.put("writing", PoemKind.orPoem(poem.kind()).noun());
        sent.put("title", poem.title().isBlank() ? "(untitled)" : poem.title());
        sent.put("language", poem.language());
        sent.put("tags", poem.tags());
        sent.put("poem", poem.body());
        if (designId != null) {
            Design design = designs.get(userId, designId);
            if (design.getLines() != null && design.getPoemId().equals(poemId)) {
                List<String> lines = List.of(poem.body().split("\n", -1));
                sent.put("linesInTheImage", design.getLines().stream()
                        .filter(i -> i < lines.size()).map(lines::get).toList());
            }
        }
        var turn = gateway.respond(new AiCall(userId, null, AiPurpose.CAPTION_SUGGESTION, ModelTier.EVERYDAY),
                new AiRequest(instructions, List.of(new AiItem.UserMessage(json.writeValueAsString(sent))), List.of(),
                        2_000, schema),
                AiStreamListener.IGNORE);
        Reply reply;
        try {
            reply = json.readValue(turn.text(), Reply.class);
        } catch (JacksonException ex) {
            throw new AiUnavailableException("the caption wasn't valid JSON", ex);
        }
        return cleaned(reply);
    }

    static Suggestion cleaned(Reply reply) {
        List<String> tags = Hashtags.normalise(reply.hashtags()).stream()
                .map(t -> t.replace(' ', '_').replace('-', '_'))
                .filter(Hashtags::valid)
                .limit(MAX_SUGGESTED_HASHTAGS)
                .toList();
        String caption = reply.caption() == null ? "" : reply.caption().strip();
        return new Suggestion(fit(caption, tags), new ArrayList<>(tags));
    }

    /** Cuts the caption, at a line or word boundary, so that it fits with the hashtags. */
    static String fit(String caption, List<String> tags) {
        String text = caption;
        while (Hashtags.length(Hashtags.postText(text, tags)) > Hashtags.MAX_CAPTION) {
            int over = Hashtags.length(Hashtags.postText(text, tags)) - Hashtags.MAX_CAPTION;
            int keep = Math.max(0, text.offsetByCodePoints(0, Math.max(0, Hashtags.length(text) - over - 1)));
            int cut = Math.max(text.lastIndexOf('\n', keep), text.lastIndexOf(' ', keep));
            text = (cut > 0 ? text.substring(0, cut) : text.substring(0, keep)).strip() + "…";
        }
        return text;
    }

    private static String resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(path + " is missing", ex);
        }
    }
}
