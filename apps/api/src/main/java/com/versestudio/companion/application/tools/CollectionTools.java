package com.versestudio.companion.application.tools;

import static com.versestudio.companion.application.tools.PoemTools.schema;

import com.versestudio.ai.application.AiTool;
import com.versestudio.collections.application.CollectionQueryService;
import com.versestudio.companion.domain.Reference;
import com.versestudio.poems.application.PoetryQueryService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Tools that read collections (ADR 0005 §5, AI-08). */
@Configuration(proxyBeanMethods = false)
public class CollectionTools {

    /** Stands in for a poem kept away from the companion: it exists, nothing more. */
    public static final String PRIVATE_POEM = "(private poem)";

    @Bean
    CompanionTool listCollections(CollectionQueryService collections) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("list_collections",
                        "The writer's collections (books, chapbooks, manuscripts), most recently edited first.",
                        schema(Map.of()));
            }

            @Override
            public String label(ToolArguments args) {
                return "Looking at your collections";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                var found = collections.list(userId, 50);
                List<Map<String, Object>> rows = found.stream().map(c -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", c.id());
                    row.put("title", c.title().isEmpty() ? "(untitled)" : c.title());
                    row.put("description", c.description());
                    row.put("poems", c.poemCount());
                    row.put("last_edited", c.updatedAt());
                    return row;
                }).toList();
                return new ToolOutcome(Map.of("count", rows.size(), "collections", rows),
                        found.stream().map(c -> new Reference(Reference.Type.COLLECTION, c.id(), c.title())).toList(),
                        rows.size() == 1 ? "1 collection" : rows.size() + " collections");
            }
        };
    }

    @Bean
    CompanionTool getCollection(CollectionQueryService collections, PoetryQueryService poems) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("get_collection",
                        "One collection: its description and sections with poem ids and titles in reading order."
                                + " Use get_poem to read a poem, or search_poems with collection_id to see openings.",
                        schema(Map.of("id", Map.of("type", "string", "description", "The collection's id")), "id"));
            }

            @Override
            public String label(ToolArguments args) {
                return "Opening a collection";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                var collection = collections.find(userId, args.required("id"))
                        .orElseThrow(() -> new ToolArguments.Invalid("No collection with that id."));
                return new ToolOutcome(describe(collection, poems.titles(userId, ids(collection))),
                        List.of(new Reference(Reference.Type.COLLECTION, collection.id(), collection.title())),
                        "1 collection");
            }
        };
    }

    public static List<String> ids(CollectionQueryService.CollectionView collection) {
        return collection.sections().stream().flatMap(s -> s.poemIds().stream()).toList();
    }

    /** The collection for the model; private poems appear only as {@link #PRIVATE_POEM}, without an id. */
    public static Map<String, Object> describe(CollectionQueryService.CollectionView collection, Map<String, String> titles) {
        List<Map<String, Object>> sections = new ArrayList<>();
        int privatePoems = 0;
        for (var section : collection.sections()) {
            List<Object> entries = new ArrayList<>();
            for (String id : section.poemIds()) {
                String title = titles.get(id);
                if (title == null) {
                    entries.add(PRIVATE_POEM);
                    privatePoems++;
                } else {
                    entries.add(Map.of("id", id, "title", title.isEmpty() ? "(untitled)" : title));
                }
            }
            sections.add(Map.of("title", section.title().isEmpty() ? "(untitled section)" : section.title(),
                    "poems", entries));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", collection.id());
        result.put("title", collection.title().isEmpty() ? "(untitled)" : collection.title());
        result.put("description", collection.description());
        result.put("sections", sections);
        result.put("private_poems_not_visible", privatePoems);
        result.put("last_edited", collection.updatedAt());
        return result;
    }
}
