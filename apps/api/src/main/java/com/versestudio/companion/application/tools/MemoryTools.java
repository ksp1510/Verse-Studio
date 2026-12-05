package com.versestudio.companion.application.tools;

import static com.versestudio.companion.application.tools.PoemTools.schema;

import com.versestudio.ai.application.AiTool;
import com.versestudio.memory.application.MemoryService;
import com.versestudio.memory.domain.Memory;
import com.versestudio.memory.domain.MemoryKind;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The companion's one memory tool (ADR 0006 §5): it can suggest remembering something.
 * Nothing is remembered until the writer accepts; offered only while memory is on.
 */
@Configuration(proxyBeanMethods = false)
class MemoryTools {

    private static final List<String> KINDS = Arrays.stream(MemoryKind.values()).map(Enum::name).toList();

    @Bean
    CompanionTool suggestMemory(MemoryService memories, JsonMapper json) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("suggest_memory",
                        "Suggest that you remember something lasting the writer has told you about themselves,"
                                + " their preferences or their projects. The writer sees it under your reply and"
                                + " decides; nothing is remembered unless they accept. At most one per reply.",
                        schema(Map.of(
                                "kind", Map.of("type", "string", "enum", KINDS, "description",
                                        "ABOUT_ME: who they are; PREFERENCE: how they like to work or get feedback;"
                                                + " PROJECT: what they're working on; STYLE: forms, images or themes"
                                                + " they say are theirs"),
                                "text", Map.of("type", "string", "maxLength", Memory.MAX_TEXT, "description",
                                        "One short sentence, about the writer, in their language. E.g. 'Wants"
                                                + " blunt feedback on line breaks.'")),
                                "kind", "text"));
            }

            @Override
            public boolean offered(String userId) {
                return memories.enabled(userId);
            }

            @Override
            public String label(ToolArguments args) {
                return "Suggesting something to remember";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                throw new IllegalStateException("suggest_memory needs its conversation");
            }

            @Override
            public ToolOutcome run(ToolContext context, ToolArguments args) {
                MemoryKind kind = args.choice("kind", MemoryKind.class);
                if (kind == null) {
                    throw new ToolArguments.Invalid("'kind' is required.");
                }
                String text = args.required("text");
                if (text.length() > Memory.MAX_TEXT) {
                    throw new ToolArguments.Invalid("Keep it under " + Memory.MAX_TEXT + " characters.");
                }
                var suggestion = memories.suggest(context.userId(), context.conversationId(), kind, text);
                if (suggestion.memory().isPresent()) {
                    return new ToolOutcome(Map.of("suggested", true, "note",
                            "Shown to the writer under your reply. Mention it in one short sentence; it isn't"
                                    + " remembered unless they accept."),
                            List.of(), "suggested a memory");
                }
                return new ToolOutcome(Map.of("suggested", false, "reason", suggestion.reason()), List.of(),
                        "not suggested");
            }

            /** The record keeps the kind, not the writer's words. */
            @Override
            public String recorded(String arguments) {
                try {
                    var kind = json.readTree(arguments == null || arguments.isBlank() ? "{}" : arguments).get("kind");
                    return json.writeValueAsString(Map.of("kind", kind == null ? "" : kind.asString()));
                } catch (JacksonException ex) {
                    return "{}";
                }
            }
        };
    }
}
