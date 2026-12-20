package com.versestudio.poems.application;

import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.poems.domain.PoemText;
import com.versestudio.poems.infrastructure.PoemSearch;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/** {@link PoetryQueryService} over the poems collection. */
@Service
class PoetryQueries implements PoetryQueryService {

    private static final int MAX_LIMIT = 20;
    private static final int TOP_TAGS = 15;

    private final PoemSearch search;
    private final MongoTemplate mongo;

    PoetryQueries(PoemSearch search, MongoTemplate mongo) {
        this.search = search;
        this.mongo = mongo;
    }

    @Override
    public List<PoemBrief> search(String userId, PoemQuery query) {
        var filter = new PoemSearch.Filter(query.text(), query.status(), query.tag(), query.language(), false,
                query.poemIds(), true, query.kind());
        var order = switch (query.sort() == null ? Sort.UPDATED : query.sort()) {
            case UPDATED -> PoemSearch.SortOrder.UPDATED;
            case WRITTEN -> PoemSearch.SortOrder.WRITTEN;
            case TITLE -> PoemSearch.SortOrder.TITLE;
        };
        int limit = Math.clamp(query.limit(), 1, MAX_LIMIT);
        return search.find(userId, filter, order, 0, limit).getContent().stream().map(PoetryQueries::brief).toList();
    }

    @Override
    public Optional<PoemDetail> find(String userId, String poemId) {
        return Optional.ofNullable(mongo.findOne(visible(userId).addCriteria(Criteria.where("_id").is(poemId)),
                        Poem.class))
                .map(PoetryQueries::detail);
    }

    @Override
    public Map<String, String> titles(String userId, Collection<String> poemIds) {
        if (poemIds.isEmpty()) {
            return Map.of();
        }
        Query query = visible(userId).addCriteria(Criteria.where("_id").in(poemIds));
        query.fields().include("title");
        return mongo.find(query, Poem.class).stream().collect(Collectors.toMap(Poem::getId, Poem::getTitle));
    }

    @Override
    public LibraryOverview overview(String userId) {
        Query query = new Query(Criteria.where("userId").is(userId).and("deletedAt").is(null));
        query.fields().include("status", "kind", "language", "tags", "writtenAt", "createdAt", "aiExcluded");
        List<Poem> all = mongo.find(query, Poem.class);
        List<Poem> visible = all.stream().filter(poem -> !poem.isAiExcluded()).toList();
        Map<String, Long> tags = visible.stream().flatMap(poem -> poem.getTags().stream())
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        Map<String, Long> topTags = tags.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(TOP_TAGS)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
        return new LibraryOverview(
                visible.size(),
                all.size() - visible.size(),
                count(visible, poem -> poem.getStatus() == null ? PoemStatus.DRAFT.name() : poem.getStatus().name()),
                count(visible, poem -> poem.getLanguage() == null ? "unspecified" : poem.getLanguage()),
                topTags,
                visible.stream().map(Poem::getWrittenAt).filter(java.util.Objects::nonNull)
                        .min(Comparator.naturalOrder()).orElse(null),
                visible.stream().map(Poem::getWrittenAt).filter(java.util.Objects::nonNull)
                        .max(Comparator.naturalOrder()).orElse(null),
                count(visible, poem -> poem.getKind().name()));
    }

    @Override
    public Map<String, Instant> visibleEditTimes(String userId) {
        Query query = visible(userId);
        query.fields().include("updatedAt");
        return mongo.find(query, Poem.class).stream()
                .collect(Collectors.toMap(Poem::getId, Poem::getUpdatedAt));
    }

    @Override
    public List<PoemDetail> findAll(String userId, Collection<String> poemIds) {
        if (poemIds.isEmpty()) {
            return List.of();
        }
        return mongo.find(visible(userId).addCriteria(Criteria.where("_id").in(poemIds)), Poem.class).stream()
                .map(PoetryQueries::detail).toList();
    }

    @Override
    public List<PoemBrief> briefs(String userId, List<String> poemIds) {
        if (poemIds.isEmpty()) {
            return List.of();
        }
        Map<String, Poem> found = mongo.find(visible(userId).addCriteria(Criteria.where("_id").in(poemIds)),
                Poem.class).stream().collect(Collectors.toMap(Poem::getId, Function.identity()));
        return poemIds.stream().map(found::get).filter(java.util.Objects::nonNull).map(PoetryQueries::brief).toList();
    }

    private static PoemDetail detail(Poem poem) {
        return new PoemDetail(poem.getId(), poem.getTitle(), poem.getBody(), poem.getStatus(), poem.getLanguage(),
                poem.getTags(), poem.getWordCount(), poem.getWrittenAt(), poem.getUpdatedAt(), poem.getKind());
    }

    private static Map<String, Long> count(List<Poem> poems, Function<Poem, String> key) {
        return poems.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.counting()));
    }

    /** The owner's poems outside the trash and not kept away from the companion. */
    private static Query visible(String userId) {
        return new Query(Criteria.where("userId").is(userId).and("deletedAt").is(null).and("aiExcluded").ne(true));
    }

    private static PoemBrief brief(Poem poem) {
        return new PoemBrief(poem.getId(), poem.getTitle(), PoemText.excerpt(poem.getBody()), poem.getStatus(),
                poem.getLanguage(), poem.getTags(), poem.getLineCount(), poem.getWrittenAt(), poem.getUpdatedAt(),
                poem.getKind());
    }

}
