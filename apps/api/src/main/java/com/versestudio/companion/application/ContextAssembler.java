package com.versestudio.companion.application;

import com.versestudio.ai.application.AiItem;
import com.versestudio.collections.application.CollectionQueryService;
import com.versestudio.companion.application.tools.CollectionTools;
import com.versestudio.companion.domain.ConversationContext;
import com.versestudio.companion.domain.ConversationMessage;
import com.versestudio.companion.domain.MessageRole;
import com.versestudio.companion.domain.Reference;
import com.versestudio.memory.application.MemoryService;
import com.versestudio.memory.domain.Memory;
import com.versestudio.memory.domain.MemoryKind;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.domain.PoemKind;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds what the model sees for one turn (ADR 0005 §4), in a fixed order so the
 * provider's prompt cache can reuse the start: the instructions, facts about the
 * library, the poem or collection the conversation is about, then the history
 * (newest kept, trimmed to a budget) and the new message. Poems kept away from the
 * companion are never included.
 */
@Component
public class ContextAssembler {

    /** About 10–15k tokens of history; older turns are dropped first. */
    static final int HISTORY_CHARS = 40_000;
    /** About 2k tokens of memories (ADR 0006 §4); the newest are kept. */
    static final int MEMORY_CHARS = 8_000;
    private static final int COLLECTIONS_LISTED = 30;

    /** What the model is given, and which items were included as context. */
    public record Assembled(String instructions, List<AiItem> input, List<Reference> references) {
    }

    private final PoetryQueryService poems;
    private final CollectionQueryService collections;
    private final MemoryService memories;
    private final JsonMapper json;
    private final Clock clock;
    private final String rules;

    public ContextAssembler(PoetryQueryService poems, CollectionQueryService collections, MemoryService memories,
                            JsonMapper json, Clock clock) {
        this.poems = poems;
        this.collections = collections;
        this.memories = memories;
        this.json = json;
        this.clock = clock;
        try {
            this.rules = new ClassPathResource("companion/instructions.md").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("companion/instructions.md is missing", ex);
        }
    }

    public Assembled assemble(String userId, String writerName, ConversationContext context,
                              List<ConversationMessage> history, String message) {
        List<Reference> references = new ArrayList<>();
        StringBuilder instructions = new StringBuilder(rules);
        instructions.append("\n\n# The writer and their library\n\n");
        instructions.append("- Name: ").append(writerName == null || writerName.isBlank() ? "(not given)" : writerName)
                .append('\n');
        instructions.append("- Today: ").append(LocalDate.now(clock.withZone(ZoneOffset.UTC))).append(" (UTC)\n");
        var overview = poems.overview(userId);
        instructions.append("- Poems you can see: ").append(overview.poems());
        if (overview.privatePoems() > 0) {
            instructions.append(" (plus ").append(overview.privatePoems()).append(" private)");
        }
        instructions.append("; languages: ").append(overview.byLanguage());
        if (overview.byKind().keySet().stream().anyMatch(kind -> !kind.equals(PoemKind.POEM.name()))) {
            instructions.append("; kinds: ").append(overview.byKind());
        }
        instructions.append('\n');
        var shelf = collections.list(userId, COLLECTIONS_LISTED);
        if (shelf.isEmpty()) {
            instructions.append("- Collections: none yet\n");
        } else {
            instructions.append("- Collections (id: title):\n");
            shelf.forEach(c -> instructions.append("  - ").append(c.id()).append(": ")
                    .append(c.title().isEmpty() ? "(untitled)" : c.title()).append('\n'));
        }
        instructions.append(memorySection(memories.forCompanion(userId)));
        current(userId, context, instructions, references);
        return new Assembled(instructions.toString(), input(history, message), references);
    }

    private void current(String userId, ConversationContext context, StringBuilder out, List<Reference> references) {
        switch (context.type()) {
            case NONE -> { }
            case POEM -> {
                var found = poems.find(userId, context.referenceId());
                String noun = found.map(p -> PoemKind.orPoem(p.kind()).noun()).orElse("poem");
                out.append("\n# This conversation is about one ").append(noun).append("\n\n");
                found.ifPresentOrElse(poem -> {
                    out.append("The writer opened this conversation from the ").append(noun)
                            .append(" below. \"This ").append(noun).append("\" means it.\n\n")
                            .append(json.writeValueAsString(java.util.Map.of(
                                    "id", poem.id(),
                                    "kind", PoemKind.orPoem(poem.kind()),
                                    "title", poem.title().isEmpty() ? "(untitled)" : poem.title(),
                                    "status", poem.status(),
                                    "tags", poem.tags(),
                                    "text", poem.body())))
                            .append('\n');
                    references.add(new Reference(Reference.Type.POEM, poem.id(), poem.title()));
                }, () -> out.append("It was opened from a poem you can't see: it is private, in the trash or"
                        + " deleted. Say so if the writer asks about \"this poem\".\n"));
            }
            case COLLECTION -> {
                out.append("\n# This conversation is about one collection\n\n");
                collections.find(userId, context.referenceId()).ifPresentOrElse(collection -> {
                    out.append("The writer opened this conversation from the collection below. \"This collection\""
                                    + " means it. Read its poems with get_poem when you need their text.\n\n")
                            .append(json.writeValueAsString(CollectionTools.describe(collection,
                                    poems.titles(userId, CollectionTools.ids(collection)))))
                            .append('\n');
                    references.add(new Reference(Reference.Type.COLLECTION, collection.id(), collection.title()));
                }, () -> out.append("It was opened from a collection that no longer exists.\n"));
            }
        }
    }

    /**
     * What the writer has asked the companion to remember, grouped by kind, newest first
     * within the budget; empty when there's nothing (or memory is off).
     */
    static String memorySection(List<Memory> remembered) {
        if (remembered.isEmpty()) {
            return "";
        }
        Map<MemoryKind, List<String>> byKind = new EnumMap<>(MemoryKind.class);
        int used = 0;
        for (Memory memory : remembered) { // newest first
            String line = "- [" + memory.kind().label() + "] " + memory.text().replace('\n', ' ') + "\n";
            used += line.length();
            if (used > MEMORY_CHARS) {
                break;
            }
            byKind.computeIfAbsent(memory.kind(), k -> new ArrayList<>()).add(line);
        }
        StringBuilder out = new StringBuilder("\n# What the writer has asked you to remember\n\n");
        byKind.values().forEach(lines -> lines.forEach(out::append));
        return out.toString();
    }

    /** Newest history that fits the budget, oldest first, then the new message. */
    static List<AiItem> input(List<ConversationMessage> history, String message) {
        Deque<AiItem> kept = new ArrayDeque<>();
        int used = message.length();
        for (int i = history.size() - 1; i >= 0; i--) {
            ConversationMessage earlier = history.get(i);
            used += earlier.content().length();
            if (used > HISTORY_CHARS) {
                break;
            }
            kept.addFirst(earlier.role() == MessageRole.USER
                    ? new AiItem.UserMessage(earlier.content())
                    : new AiItem.AssistantMessage(earlier.content()));
        }
        List<AiItem> input = new ArrayList<>(kept);
        input.add(new AiItem.UserMessage(message));
        return input;
    }
}
