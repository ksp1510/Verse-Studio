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
import com.versestudio.literary.domain.InspirationSet;
import com.versestudio.literary.infrastructure.InspirationSetRepository;
import com.versestudio.memory.application.MemoryService;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.application.PoetryQueryService.PoemBrief;
import com.versestudio.poems.application.PoetryQueryService.PoemQuery;
import com.versestudio.poems.domain.PoemStatus;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writing prompts drawn from the writer's own work (ADR 0007 §5). The model sees the library's
 * shape, recent poems' openings (never kept-away poems) and remembered memories.
 */
@Service
public class InspirationService {

    static final int PROMPTS = 6;
    static final int RECENT = 15;
    static final int OLD_DRAFTS = 8;
    static final int KEPT = 10;
    static final int MAX_OUTPUT_TOKENS = 6_000;

    record Reply(List<InspirationSet.Prompt> prompts) {
    }

    private final PoetryQueryService poems;
    private final MemoryService memories;
    private final InspirationSetRepository sets;
    private final AiGateway gateway;
    private final AiProperties properties;
    private final LiteraryAccess access;
    private final JsonMapper json;
    private final Clock clock;
    private final String instructions;
    private final AiRequest.ResponseSchema schema;

    public InspirationService(PoetryQueryService poems, MemoryService memories, InspirationSetRepository sets,
                              AiGateway gateway, AiProperties properties, LiteraryAccess access, JsonMapper json,
                              Clock clock) {
        this.poems = poems;
        this.memories = memories;
        this.sets = sets;
        this.gateway = gateway;
        this.properties = properties;
        this.access = access;
        this.json = json;
        this.clock = clock;
        this.instructions = resource("literary/inspiration.md");
        this.schema = new AiRequest.ResponseSchema("writing_prompts",
                json.readValue(resource("literary/inspiration.schema.json"), new TypeReference<Map<String, Object>>() { }));
    }

    /** The latest set, without a model call. */
    public Optional<InspirationSet> latest(String userId) {
        return sets.findFirstByUserIdOrderByCreatedAtDesc(userId);
    }

    /** A fresh set of prompts, kept as the latest. */
    public InspirationSet generate(String userId) {
        access.checkEnabled(userId);
        var overview = poems.overview(userId);
        List<PoemBrief> recent = poems.search(userId, new PoemQuery(null, null, null, null, null,
                PoetryQueryService.Sort.UPDATED, RECENT));
        Set<String> seen = recent.stream().map(PoemBrief::id).collect(Collectors.toSet());
        List<PoemBrief> drafts = poems.search(userId, new PoemQuery(null, PoemStatus.DRAFT, null, null, null,
                PoetryQueryService.Sort.UPDATED, 20));
        List<PoemBrief> olderDrafts = drafts.stream().filter(d -> !seen.contains(d.id())).toList();
        olderDrafts = olderDrafts.subList(Math.max(0, olderDrafts.size() - OLD_DRAFTS), olderDrafts.size());

        Map<String, Object> context = new LinkedHashMap<>();
        Map<String, Object> library = new LinkedHashMap<>();
        library.put("poems", overview.poems());
        library.put("by_status", overview.byStatus());
        library.put("by_language", overview.byLanguage());
        library.put("top_tags", overview.topTags());
        context.put("library", library);
        context.put("recent_poems", recent.stream().map(InspirationService::row).toList());
        context.put("older_drafts", olderDrafts.stream().map(InspirationService::row).toList());
        context.put("remembered", memories.forCompanion(userId).stream()
                .map(m -> m.kind().label() + ": " + m.text()).toList());

        var turn = gateway.respond(new AiCall(userId, null, AiPurpose.INSPIRATION, ModelTier.EVERYDAY),
                new AiRequest(instructions, List.of(new AiItem.UserMessage(json.writeValueAsString(context))),
                        List.of(), MAX_OUTPUT_TOKENS, schema),
                AiStreamListener.IGNORE);
        if (turn.truncated()) {
            throw new AiUnavailableException("prompts were cut short", null);
        }
        Reply reply;
        try {
            reply = json.readValue(turn.text(), Reply.class);
        } catch (JacksonException ex) {
            throw new AiUnavailableException("prompts weren't valid JSON", ex);
        }
        Set<String> sent = new java.util.HashSet<>(seen);
        olderDrafts.forEach(d -> sent.add(d.id()));
        List<InspirationSet.Prompt> prompts = clean(reply.prompts(), sent);
        if (prompts.isEmpty()) {
            throw new AiUnavailableException("no usable prompts", null);
        }
        InspirationSet saved = sets.save(new InspirationSet(null, userId, prompts,
                properties.model(ModelTier.EVERYDAY).name(), Instant.now(clock)));
        trim(userId);
        return saved;
    }

    /** Drops empty prompts; a poem id that wasn't sent is removed, and a REVISIT without one becomes a THEME. */
    static List<InspirationSet.Prompt> clean(List<InspirationSet.Prompt> prompts, Set<String> sentIds) {
        List<InspirationSet.Prompt> kept = new ArrayList<>();
        for (InspirationSet.Prompt p : prompts == null ? List.<InspirationSet.Prompt>of() : prompts) {
            if (p == null || p.prompt() == null || p.prompt().isBlank()) {
                continue;
            }
            String poemId = p.poemId() != null && sentIds.contains(p.poemId()) ? p.poemId() : null;
            InspirationSet.Kind kind = p.kind() == null ? InspirationSet.Kind.THEME : p.kind();
            if (kind == InspirationSet.Kind.REVISIT && poemId == null) {
                kind = InspirationSet.Kind.THEME;
            }
            kept.add(new InspirationSet.Prompt(kind, p.title() == null ? "" : p.title().strip(), p.prompt().strip(),
                    kind == InspirationSet.Kind.REVISIT ? poemId : null));
            if (kept.size() == PROMPTS) {
                break;
            }
        }
        return kept;
    }

    private void trim(String userId) {
        List<InspirationSet> all = sets.findByUserIdOrderByCreatedAtDesc(userId);
        if (all.size() > KEPT) {
            sets.deleteAll(all.subList(KEPT, all.size()));
        }
    }

    private static Map<String, Object> row(PoemBrief poem) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", poem.id());
        row.put("title", poem.title().isBlank() ? "(untitled)" : poem.title());
        row.put("status", poem.status());
        row.put("language", poem.language());
        row.put("tags", poem.tags());
        row.put("opening", poem.opening());
        return row;
    }

    private static String resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(path + " is missing", ex);
        }
    }
}
