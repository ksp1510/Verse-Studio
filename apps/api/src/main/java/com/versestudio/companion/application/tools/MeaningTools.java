package com.versestudio.companion.application.tools;

import static com.versestudio.companion.application.tools.PoemTools.schema;

import com.versestudio.ai.application.AiTool;
import com.versestudio.companion.domain.Reference;
import com.versestudio.memory.application.SemanticSearch;
import com.versestudio.memory.application.SemanticSearch.Match;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.application.PoetryQueryService.PoemBrief;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Finding poems by meaning (ADR 0006 §9, PRD MEM-06). Offered while meaning search can
 * run; every result is read through the poetry query service, so poems kept away from
 * the companion never appear.
 */
@Configuration(proxyBeanMethods = false)
class MeaningTools {

    @Bean
    CompanionTool findPoemsByMeaning(SemanticSearch search, PoetryQueryService poems) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("find_poems_by_meaning",
                        "Find the writer's poems by what they're about, not their exact words: a theme, mood,"
                                + " image or situation ('trust', 'leaving home', 'a mother's hands'). Works across"
                                + " languages. Returns the closest poems, best first, with how close they are;"
                                + " read them with get_poem before describing them.",
                        schema(Map.of(
                                "about", Map.of("type", "string", "description",
                                        "What the poems should be about, in a few words or a sentence"),
                                "limit", Map.of("type", "integer", "minimum", 1, "maximum", 10)),
                                "about"));
            }

            @Override
            public boolean offered(String userId) {
                return search.available(userId);
            }

            @Override
            public String label(ToolArguments args) {
                String about = args.text("about");
                return about == null ? "Looking for poems by meaning" : "Looking for poems about “" + about + "”";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                String about = args.required("about");
                if (about.length() > 1000) {
                    throw new ToolArguments.Invalid("Describe it in fewer words.");
                }
                return results(userId, poems, search.about(userId, about, args.number("limit", 6, 1, 10)));
            }
        };
    }

    @Bean
    CompanionTool similarPoems(SemanticSearch search, PoetryQueryService poems) {
        return new CompanionTool() {
            @Override
            public AiTool definition() {
                return new AiTool("similar_poems",
                        "The writer's poems closest in meaning to one poem (its themes, images and mood), best"
                                + " first. For 'which of my poems is this closest to?'.",
                        schema(Map.of(
                                "poem_id", Map.of("type", "string", "description", "The poem's id"),
                                "limit", Map.of("type", "integer", "minimum", 1, "maximum", 10)),
                                "poem_id"));
            }

            @Override
            public boolean offered(String userId) {
                return search.available(userId);
            }

            @Override
            public String label(ToolArguments args) {
                return "Looking for poems like this one";
            }

            @Override
            public ToolOutcome run(String userId, ToolArguments args) {
                var found = search.similarTo(userId, args.required("poem_id"), args.number("limit", 5, 1, 10))
                        .orElseThrow(() -> new ToolArguments.Invalid(
                                "No poem with that id that you can read (it may be private, in the trash, or not exist)."));
                return results(userId, poems, found);
            }
        };
    }

    /** Matches as poem summaries with how close each is; poems no longer visible are dropped. */
    static ToolOutcome results(String userId, PoetryQueryService poems, List<Match> matches) {
        Map<String, Match> byId = matches.stream().collect(Collectors.toMap(Match::poemId, Function.identity()));
        List<PoemBrief> found = poems.briefs(userId, matches.stream().map(Match::poemId).toList());
        List<Map<String, Object>> rows = found.stream().map(brief -> {
            Map<String, Object> row = new LinkedHashMap<>(PoemTools.row(brief));
            row.put("match", byId.get(brief.id()).strong() ? "strong" : "related");
            return row;
        }).toList();
        List<Reference> references = found.stream()
                .map(p -> new Reference(Reference.Type.POEM, p.id(), p.title())).toList();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", found.size());
        result.put("poems", rows);
        if (found.isEmpty()) {
            result.put("note", "Nothing close in meaning. Try other words, or search_poems for exact words.");
        }
        return new ToolOutcome(result, references, found.size() == 1 ? "1 poem" : found.size() + " poems");
    }
}
