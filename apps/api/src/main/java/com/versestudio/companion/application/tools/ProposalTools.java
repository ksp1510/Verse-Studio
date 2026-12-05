package com.versestudio.companion.application.tools;

import static com.versestudio.companion.application.tools.PoemTools.schema;

import com.versestudio.ai.application.AiTool;
import com.versestudio.literary.application.ProposalService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The companion proposes; the writer applies (ADR 0007 §4). Both tools store a proposal
 * shown under the reply with Apply and Dismiss. Their arguments hold poem text, so the
 * conversation's record keeps only the poem id.
 */
@Configuration(proxyBeanMethods = false)
class ProposalTools {

    @Bean
    CompanionTool proposeRevision(ProposalService proposals, JsonMapper json) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("propose_revision",
                        "Propose a revised version of one of the writer's poems: the whole poem as it would read."
                                + " The writer sees the changes marked line by line and decides whether to apply"
                                + " it; nothing changes until they do. Use it when they ask you to edit, revise,"
                                + " shorten, fix or rewrite a poem, or accept edits you suggested.",
                        schema(Map.of(
                                "poem_id", Map.of("type", "string", "description", "The poem to revise"),
                                "body", Map.of("type", "string", "maxLength", ProposalService.MAX_BODY,
                                        "description", "The complete revised text, every line, with its line and"
                                                + " stanza breaks (\\n, and a blank line between stanzas)"),
                                "title", Map.of("type", "string", "maxLength", ProposalService.MAX_TITLE,
                                        "description", "A new title, only if the writer asked for one; omit to"
                                                + " keep the current title"),
                                "note", Map.of("type", "string", "maxLength", ProposalService.MAX_NOTE,
                                        "description", "One or two sentences on what changed and why")),
                                "poem_id", "body", "note"));
            }

            @Override
            public String label(ToolArguments args) {
                return "Preparing a revision";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                throw new IllegalStateException("propose_revision needs its conversation");
            }

            @Override
            public ToolOutcome run(ToolContext context, ToolArguments args) {
                try {
                    proposals.proposeRevision(context.userId(), context.conversationId(), args.required("poem_id"),
                            args.text("title"), args.required("body"), args.text("note"));
                } catch (ProposalService.Rejected ex) {
                    return new ToolOutcome(Map.of("proposed", false, "reason", ex.getMessage()), List.of(),
                            "not proposed");
                }
                return new ToolOutcome(Map.of("proposed", true, "note", PROPOSED), List.of(), "proposed a revision");
            }

            @Override
            public String recorded(String arguments) {
                return only(json, arguments, "poem_id");
            }
        };
    }

    @Bean
    CompanionTool proposeNewPoem(ProposalService proposals, JsonMapper json) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("propose_new_poem",
                        "Propose a new poem for the writer's library: a translation, a variation, or a draft"
                                + " they asked you for. The writer sees it and can save it as a new poem; nothing"
                                + " is created until they do. Never use it to replace an existing poem.",
                        schema(Map.of(
                                "title", Map.of("type", "string", "maxLength", ProposalService.MAX_TITLE),
                                "body", Map.of("type", "string", "maxLength", ProposalService.MAX_BODY,
                                        "description", "The complete text, with its line and stanza breaks"),
                                "language", Map.of("type", "string", "description",
                                        "Language code of the new poem: en, gu or hi"),
                                "note", Map.of("type", "string", "maxLength", ProposalService.MAX_NOTE,
                                        "description", "One or two sentences on the choices you made"),
                                "source_poem_id", Map.of("type", "string", "description",
                                        "The poem it was made from, e.g. the original of a translation")),
                                "title", "body", "language", "note"));
            }

            @Override
            public String label(ToolArguments args) {
                return "Preparing a new poem";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                throw new IllegalStateException("propose_new_poem needs its conversation");
            }

            @Override
            public ToolOutcome run(ToolContext context, ToolArguments args) {
                try {
                    proposals.proposeNewPoem(context.userId(), context.conversationId(), args.text("title"),
                            args.required("body"), args.text("language"), args.text("note"),
                            args.text("source_poem_id"));
                } catch (ProposalService.Rejected ex) {
                    return new ToolOutcome(Map.of("proposed", false, "reason", ex.getMessage()), List.of(),
                            "not proposed");
                }
                return new ToolOutcome(Map.of("proposed", true, "note", PROPOSED), List.of(), "proposed a new poem");
            }

            @Override
            public String recorded(String arguments) {
                return only(json, arguments, "source_poem_id");
            }
        };
    }

    private static final String PROPOSED = "Shown to the writer under your reply with the changes marked. Say in"
            + " one short sentence that you've proposed it for them to apply; don't repeat the whole poem, and never"
            + " say you changed or created anything.";

    /** Keeps one id from the arguments, never the poem's words. */
    private static String only(JsonMapper json, String arguments, String key) {
        try {
            var value = json.readTree(arguments == null || arguments.isBlank() ? "{}" : arguments).get(key);
            Map<String, String> kept = new LinkedHashMap<>();
            if (value != null && value.isString()) {
                kept.put(key, value.asString());
            }
            return json.writeValueAsString(kept);
        } catch (JacksonException ex) {
            return "{}";
        }
    }
}
