package com.versestudio.literary.application;

import com.versestudio.ai.application.AiCall;
import com.versestudio.ai.application.AiGateway;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiProperties;
import com.versestudio.ai.application.AiRequest;
import com.versestudio.ai.application.AiStreamListener;
import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.ModelTier;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.literary.domain.Analysis;
import com.versestudio.literary.domain.PoemAnalysis;
import com.versestudio.literary.infrastructure.PoemAnalysisRepository;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.application.PoetryQueryService.PoemDetail;
import com.versestudio.poems.domain.PoemDeletedEvent;
import com.versestudio.poems.domain.PoemKind;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * A structured, grounded reading of one poem (ADR 0007 §3): made on request with the
 * deep model, checked against the poem's text, and kept until the poem's text changes.
 */
@Service
public class AnalysisService {

    static final int MAX_OUTPUT_TOKENS = 12_000;

    /** @param current false when the poem's title or text changed since */
    public record Kept(Analysis analysis, String model, Instant createdAt, boolean current) {
    }

    private final PoetryQueryService poems;
    private final PoemAnalysisRepository analyses;
    private final AiGateway gateway;
    private final AiProperties properties;
    private final LiteraryAccess access;
    private final JsonMapper json;
    private final Clock clock;
    /** Reading rules for each kind of writing; the answer's shape is the same for all. */
    private final Map<PoemKind, String> instructions;
    private final AiRequest.ResponseSchema schema;

    public AnalysisService(PoetryQueryService poems, PoemAnalysisRepository analyses, AiGateway gateway,
                           AiProperties properties, LiteraryAccess access, JsonMapper json, Clock clock) {
        this.poems = poems;
        this.analyses = analyses;
        this.gateway = gateway;
        this.properties = properties;
        this.access = access;
        this.json = json;
        this.clock = clock;
        this.instructions = Map.of(
                PoemKind.POEM, resource("literary/analysis.md"),
                PoemKind.STORY, resource("literary/analysis-story.md"),
                PoemKind.LETTER, resource("literary/analysis-letter.md"),
                PoemKind.ESSAY, resource("literary/analysis-essay.md"));
        this.schema = new AiRequest.ResponseSchema("poem_analysis",
                json.readValue(resource("literary/analysis.schema.json"), new TypeReference<Map<String, Object>>() { }));
    }

    /** The kept analysis of a visible poem, if there is one. */
    public Optional<Kept> get(String userId, String poemId) {
        PoemDetail poem = visible(userId, poemId);
        String hash = LiteraryAccess.hash(poem.kind(), poem.title(), poem.body());
        return analyses.findByPoemIdAndUserId(poemId, userId)
                .map(kept -> new Kept(kept.analysis(), kept.model(), kept.createdAt(), hash.equals(kept.contentHash())));
    }

    /** Analyses the poem as it is now, replacing any earlier analysis. */
    public Kept analyse(String userId, String poemId) {
        access.checkEnabled(userId);
        PoemDetail poem = visible(userId, poemId);
        Map<String, Object> sent = new LinkedHashMap<>();
        PoemKind kind = PoemKind.orPoem(poem.kind());
        sent.put("kind", kind.noun());
        sent.put("title", poem.title().isBlank() ? "(untitled)" : poem.title());
        sent.put("language", poem.language());
        sent.put("text", poem.body());
        var turn = gateway.respond(new AiCall(userId, null, AiPurpose.POEM_ANALYSIS, ModelTier.DEEP),
                new AiRequest(instructions.get(kind), List.of(new AiItem.UserMessage(json.writeValueAsString(sent))), List.of(),
                        MAX_OUTPUT_TOKENS, schema),
                AiStreamListener.IGNORE);
        if (turn.truncated()) {
            throw new AiUnavailableException("analysis was cut short", null);
        }
        Analysis analysis;
        try {
            analysis = json.readValue(turn.text(), Analysis.class);
        } catch (JacksonException ex) {
            throw new AiUnavailableException("analysis wasn't valid JSON", ex);
        }
        Analysis grounded = ground(analysis, poem.title() + "\n" + poem.body());
        String model = properties.model(ModelTier.DEEP).name();
        PoemAnalysis kept = analyses.save(new PoemAnalysis(poemId, userId, LiteraryAccess.hash(kind, poem.title(), poem.body()),
                model, grounded, Instant.now(clock)));
        return new Kept(kept.analysis(), kept.model(), kept.createdAt(), true);
    }

    /** Keeps only what quotes the poem exactly (PRD LIT-02), within the promised limits. */
    static Analysis ground(Analysis analysis, String text) {
        Predicate<String> quoted = quote -> Quotes.in(quote, text);
        int score = Math.clamp(analysis.originality() == null ? 5 : analysis.originality().score(), 1, 10);
        return new Analysis(
                nonNull(analysis.summary()),
                new Analysis.Originality(score, analysis.originality() == null ? "" : nonNull(analysis.originality().reason())),
                list(analysis.imagery()).stream().filter(p -> quoted.test(p.quote())).limit(4).toList(),
                list(analysis.sound()).stream().filter(p -> quoted.test(p.quote())).limit(4).toList(),
                nonNull(analysis.form()),
                nonNull(analysis.tone()),
                analysis.strongest() != null && quoted.test(analysis.strongest().quote()) ? analysis.strongest() : null,
                list(analysis.toWorkOn()).stream().filter(w -> quoted.test(w.quote())).limit(3).toList(),
                list(analysis.titles()).stream().filter(t -> t != null && !t.isBlank()).map(String::strip).limit(3).toList());
    }

    @EventListener
    void onPoemDeleted(PoemDeletedEvent event) {
        analyses.deleteById(event.poemId());
    }

    private PoemDetail visible(String userId, String poemId) {
        return poems.find(userId, poemId).orElseThrow(() -> new ResourceNotFoundException("Poem"));
    }

    private static <T> List<T> list(List<T> items) {
        return items == null ? List.of() : items;
    }

    private static String nonNull(String text) {
        return text == null ? "" : text.strip();
    }

    private static String resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(path + " is missing", ex);
        }
    }
}
