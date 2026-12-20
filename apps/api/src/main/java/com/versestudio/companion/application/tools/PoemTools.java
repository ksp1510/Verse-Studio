package com.versestudio.companion.application.tools;

import com.versestudio.ai.application.AiTool;
import com.versestudio.companion.domain.Reference;
import com.versestudio.collections.application.CollectionQueryService;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.application.PoetryQueryService.PoemBrief;
import com.versestudio.poems.application.PoetryQueryService.PoemQuery;
import com.versestudio.poems.domain.PoemKind;
import com.versestudio.poems.domain.PoemStatus;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Tools that read poems (ADR 0005 §5, AI-07). */
@Configuration(proxyBeanMethods = false)
class PoemTools {

    private static final List<String> STATUSES = java.util.Arrays.stream(PoemStatus.values()).map(Enum::name).toList();
    private static final List<String> KINDS = java.util.Arrays.stream(PoemKind.values()).map(Enum::name).toList();

    @Bean
    CompanionTool searchPoems(PoetryQueryService poems, CollectionQueryService collections) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("search_poems",
                        "Find the writer's poems, stories, letters and essays. 'query' matches words or phrases in"
                                + " the title or text (exact substring, any language; not meaning, so try several"
                                + " words, synonyms and other languages). All filters are optional; with none, lists"
                                + " everything. Returns titles and opening lines; use get_poem for a whole piece.",
                        schema(Map.of(
                                "query", Map.of("type", "string", "description", "Words to find in titles or lines"),
                                "status", Map.of("type", "string", "enum", STATUSES),
                                "kind", Map.of("type", "string", "enum", KINDS,
                                        "description", "Only this kind of writing"),
                                "tag", Map.of("type", "string", "description", "One tag, as the writer uses it"),
                                "language", Map.of("type", "string", "description", "Language code: en, gu, hi…"),
                                "collection_id", Map.of("type", "string", "description", "Only poems in this collection"),
                                "sort", Map.of("type", "string", "enum", List.of("UPDATED", "WRITTEN", "TITLE"),
                                        "description", "UPDATED: recently edited first (default); WRITTEN: newest first"),
                                "limit", Map.of("type", "integer", "minimum", 1, "maximum", 20))));
            }

            @Override
            public String label(ToolArguments args) {
                String query = args.text("query");
                return query == null ? "Looking through your poems" : "Searching your poems for “" + query + "”";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                List<String> ids = null;
                String collectionId = args.text("collection_id");
                if (collectionId != null) {
                    var collection = collections.find(userId, collectionId)
                            .orElseThrow(() -> new ToolArguments.Invalid("No collection with that id."));
                    ids = collection.sections().stream().flatMap(s -> s.poemIds().stream()).toList();
                }
                var found = poems.search(userId, new PoemQuery(args.text("query"),
                        args.choice("status", PoemStatus.class), args.text("tag"), args.text("language"), ids,
                        args.choice("sort", PoetryQueryService.Sort.class), args.number("limit", 10, 1, 20),
                        args.choice("kind", PoemKind.class)));
                return briefs(found);
            }
        };
    }

    @Bean
    CompanionTool recentPoems(PoetryQueryService poems) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("recent_poems", "The writer's most recently edited poems, newest first.",
                        schema(Map.of("limit", Map.of("type", "integer", "minimum", 1, "maximum", 20))));
            }

            @Override
            public String label(ToolArguments args) {
                return "Looking at your recent work";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                return briefs(poems.search(userId, new PoemQuery(null, null, null, null, null,
                        PoetryQueryService.Sort.UPDATED, args.number("limit", 10, 1, 20))));
            }
        };
    }

    @Bean
    CompanionTool getPoem(PoetryQueryService poems, CollectionQueryService collections) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("get_poem",
                        "One poem, story, letter or essay in full: kind, title, every line, status, tags and dates.",
                        schema(Map.of("id", Map.of("type", "string", "description", "The poem's id")), "id"));
            }

            @Override
            public String label(ToolArguments args) {
                return "Reading a poem";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                var poem = poems.find(userId, args.required("id")).orElseThrow(() -> new ToolArguments.Invalid(
                        "No poem with that id that you can read (it may be private, in the trash, or not exist)."));
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("id", poem.id());
                result.put("kind", PoemKind.orPoem(poem.kind()));
                result.put("title", poem.title().isEmpty() ? "(untitled)" : poem.title());
                result.put("text", poem.body());
                result.put("status", poem.status());
                result.put("language", poem.language());
                result.put("tags", poem.tags());
                result.put("words", poem.wordCount());
                result.put("written", poem.writtenAt());
                result.put("last_edited", poem.updatedAt());
                return new ToolOutcome(result, List.of(new Reference(Reference.Type.POEM, poem.id(), poem.title())),
                        "1 poem");
            }
        };
    }

    @Bean
    CompanionTool libraryOverview(PoetryQueryService poems) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("library_overview",
                        "Counts across the whole library: pieces by kind, status and language, the most used tags, and"
                                + " the date range. Use for 'how many' and 'what do I write about most' questions.",
                        schema(Map.of()));
            }

            @Override
            public String label(ToolArguments args) {
                return "Looking over your library";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                var overview = poems.overview(userId);
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("poems", overview.poems());
                result.put("private_poems_not_visible", overview.privatePoems());
                result.put("by_kind", overview.byKind());
                result.put("by_status", overview.byStatus());
                result.put("by_language", overview.byLanguage());
                result.put("top_tags", overview.topTags());
                result.put("first_written", overview.firstWritten());
                result.put("last_written", overview.lastWritten());
                return new ToolOutcome(result, List.of(), overview.poems() + " poems counted");
            }
        };
    }

    static ToolOutcome briefs(List<PoemBrief> found) {
        List<Map<String, Object>> rows = found.stream().map(PoemTools::row).toList();
        List<Reference> references = found.stream()
                .map(p -> new Reference(Reference.Type.POEM, p.id(), p.title())).toList();
        return new ToolOutcome(Map.of("count", found.size(), "poems", rows), references,
                found.size() == 1 ? "1 poem" : found.size() + " poems");
    }

    static Map<String, Object> row(PoemBrief poem) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", poem.id());
        row.put("kind", PoemKind.orPoem(poem.kind()));
        row.put("title", poem.title().isEmpty() ? "(untitled)" : poem.title());
        row.put("opening", poem.opening());
        row.put("status", poem.status());
        row.put("language", poem.language());
        row.put("tags", poem.tags());
        row.put("lines", poem.lineCount());
        row.put("written", poem.writtenAt());
        row.put("last_edited", poem.updatedAt());
        return row;
    }

    static Map<String, Object> schema(Map<String, Object> properties, String... required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", List.of(required));
        schema.put("additionalProperties", false);
        return schema;
    }
}
