package com.versestudio.design.application;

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
import com.versestudio.design.domain.DesignStyle;
import com.versestudio.memory.application.CompanionAccess;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.domain.PoemKind;
import com.versestudio.poems.domain.PoemText;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Suggest a design (ADR 0008 §4): the everyday model picks lines, a template, font and
 * colours. The answer is checked: the range is kept within the poem (2 to 8 lines, no
 * blank lines at the edges), colours must be colours, and the text must be readable.
 */
@Service
public class DesignSuggestionService {

    static final int MIN_LINES = 2;
    static final int MAX_LINES = 8;
    /** Prose: each line is a paragraph, so a design shows one to three short ones. */
    static final int MAX_PARAGRAPHS = 3;
    static final int MAX_PROSE_WORDS = 90;
    static final Set<String> TEMPLATES = Set.of("PAPER", "MINIMAL", "NIGHT", "BOLD", "FRAME", "DUSK");
    private static final Pattern COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");

    /** @param lines 0-based line numbers of the poem to show */
    public record Suggestion(List<Integer> lines, String template, DesignStyle.Font font, List<String> background,
                             String textColor, String accentColor, String reason) {
    }

    record Reply(int lineStart, int lineEnd, String template, DesignStyle.Font font, String background,
                 String gradientEnd, String textColor, String accentColor, String reason) {
    }

    private final PoetryQueryService poems;
    private final CompanionAccess companion;
    private final AiGateway gateway;
    private final JsonMapper json;
    private final String instructions;
    private final AiRequest.ResponseSchema schema;

    public DesignSuggestionService(PoetryQueryService poems, CompanionAccess companion, AiGateway gateway,
                                   JsonMapper json) {
        this.poems = poems;
        this.companion = companion;
        this.gateway = gateway;
        this.json = json;
        this.instructions = resource("design/suggestion.md");
        this.schema = new AiRequest.ResponseSchema("design_suggestion",
                json.readValue(resource("design/suggestion.schema.json"), new TypeReference<Map<String, Object>>() { }));
    }

    public Suggestion suggest(String userId, String poemId) {
        if (!companion.allows(userId)) {
            throw new DomainException(ErrorCode.AI_DISABLED,
                    "The companion is switched off. Turn it on in Settings → Preferences.");
        }
        var poem = poems.find(userId, poemId).orElseThrow(() -> new ResourceNotFoundException("Poem"));
        List<String> lines = List.of(poem.body().split("\n", -1));
        if (lines.stream().allMatch(String::isBlank)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "The poem has no lines to design yet.");
        }
        StringBuilder numbered = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            numbered.append(i + 1).append(": ").append(lines.get(i).isBlank() ? "(blank)" : lines.get(i)).append('\n');
        }
        Map<String, Object> sent = new LinkedHashMap<>();
        PoemKind kind = PoemKind.orPoem(poem.kind());
        sent.put("kind", kind.noun());
        sent.put("title", poem.title().isBlank() ? "(untitled)" : poem.title());
        sent.put("language", poem.language());
        sent.put("tags", poem.tags());
        sent.put("lines", numbered.toString());
        var turn = gateway.respond(new AiCall(userId, null, AiPurpose.DESIGN_SUGGESTION, ModelTier.EVERYDAY),
                new AiRequest(instructions, List.of(new AiItem.UserMessage(json.writeValueAsString(sent))), List.of(),
                        3_000, schema),
                AiStreamListener.IGNORE);
        Reply reply;
        try {
            reply = json.readValue(turn.text(), Reply.class);
        } catch (JacksonException ex) {
            throw new AiUnavailableException("the suggestion wasn't valid JSON", ex);
        }
        return checked(reply, lines, kind);
    }

    static Suggestion checked(Reply reply, List<String> lines) {
        return checked(reply, lines, PoemKind.POEM);
    }

    static Suggestion checked(Reply reply, List<String> lines, PoemKind kind) {
        String template = reply.template() != null && TEMPLATES.contains(reply.template()) ? reply.template() : "PAPER";
        DesignStyle style = DesignStyle.paper();
        List<String> background = new ArrayList<>();
        background.add(color(reply.background(), style.background().getFirst()));
        if (reply.gradientEnd() != null && COLOR.matcher(reply.gradientEnd()).matches()) {
            background.add(reply.gradientEnd().toLowerCase(Locale.ROOT));
        }
        String text = Contrast.readable(color(reply.textColor(), style.textColor()), background);
        String accent = color(reply.accentColor(), text);
        List<Integer> chosen = kind.isProse()
                ? passage(reply.lineStart(), reply.lineEnd(), lines)
                : range(reply.lineStart(), reply.lineEnd(), lines);
        return new Suggestion(chosen, template,
                reply.font() == null ? DesignStyle.Font.SERIF : reply.font(), List.copyOf(background), text, accent,
                reply.reason() == null ? "" : reply.reason().strip());
    }

    /** The model's 1-based range, kept within the poem: 2 to 8 lines, no blank lines at the edges. */
    static List<Integer> range(int start, int end, List<String> lines) {
        int n = lines.size();
        int from = Math.clamp(Math.min(start, end) - 1, 0, n - 1);
        int to = Math.clamp(Math.max(start, end) - 1, 0, n - 1);
        to = Math.min(to, from + MAX_LINES - 1);
        while (from < to && lines.get(from).isBlank()) {
            from++;
        }
        while (to > from && lines.get(to).isBlank()) {
            to--;
        }
        // Too few lines with words: widen, forward first, within the limit.
        while (words(lines, from, to) < MIN_LINES && to - from + 1 < MAX_LINES && (to < n - 1 || from > 0)) {
            if (to < n - 1) {
                to++;
            } else {
                from--;
            }
        }
        while (to > from && lines.get(to).isBlank()) {
            to--;
        }
        while (from < to && lines.get(from).isBlank()) {
            from++;
        }
        return IntStream.rangeClosed(from, to).boxed().toList();
    }

    /**
     * Prose: the model's paragraphs, kept within the piece: one to three, no blank ones at
     * the edges, and shortened from the end while over {@link #MAX_PROSE_WORDS} words.
     */
    static List<Integer> passage(int start, int end, List<String> lines) {
        int n = lines.size();
        int from = Math.clamp(Math.min(start, end) - 1, 0, n - 1);
        int to = Math.clamp(Math.max(start, end) - 1, 0, n - 1);
        while (from < to && lines.get(from).isBlank()) {
            from++;
        }
        while (from < n - 1 && lines.get(from).isBlank()) {
            from++;
            to = Math.max(to, from);
        }
        List<Integer> kept = new ArrayList<>();
        int wordsSoFar = 0;
        for (int i = from; i <= to; i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            int words = PoemText.wordCount(lines.get(i));
            if (!kept.isEmpty() && (kept.size() == MAX_PARAGRAPHS || wordsSoFar + words > MAX_PROSE_WORDS)) {
                break;
            }
            kept.add(i);
            wordsSoFar += words;
        }
        return kept.isEmpty() ? List.of(from) : List.copyOf(kept);
    }

    private static long words(List<String> lines, int from, int to) {
        return IntStream.rangeClosed(from, to).filter(i -> !lines.get(i).isBlank()).count();
    }

    private static String color(String value, String fallback) {
        return value != null && COLOR.matcher(value).matches() ? value.toLowerCase(Locale.ROOT) : fallback;
    }

    private static String resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(path + " is missing", ex);
        }
    }
}
