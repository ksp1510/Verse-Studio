package com.versestudio.poems.infrastructure;

import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemKind;
import com.versestudio.poems.domain.PoemStatus;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Component;

/**
 * Library listing and search. {@code text} is a case-insensitive substring match
 * on title and body: it works the same for every script (English, Gujarati,
 * Hindi), and one writer's library is small enough to scan.
 */
@Component
public class PoemSearch {

    public enum SortOrder {
        UPDATED(Sort.by(Sort.Direction.DESC, "updatedAt")),
        WRITTEN(Sort.by(Sort.Direction.DESC, "writtenAt")),
        TITLE(Sort.by(Sort.Direction.ASC, "title").and(Sort.by(Sort.Direction.DESC, "updatedAt")));

        private final Sort sort;

        SortOrder(Sort sort) {
            this.sort = sort;
        }
    }

    /**
     * @param ids          only these poems (null for any)
     * @param forCompanion leave out poems kept away from the companion (ADR 0005 §7)
     * @param kind         only this kind of writing (null for any)
     */
    public record Filter(String text, PoemStatus status, String tag, String language, boolean trashed,
                         java.util.Collection<String> ids, boolean forCompanion, PoemKind kind) {

        public Filter(String text, PoemStatus status, String tag, String language, boolean trashed) {
            this(text, status, tag, language, trashed, null, false, null);
        }

        public Filter(String text, PoemStatus status, String tag, String language, boolean trashed,
                      PoemKind kind) {
            this(text, status, tag, language, trashed, null, false, kind);
        }
    }

    private final MongoTemplate mongo;

    public PoemSearch(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Page<Poem> find(String userId, Filter filter, SortOrder order, int page, int size) {
        Criteria criteria = Criteria.where("userId").is(userId);
        criteria = filter.trashed()
                ? criteria.and("deletedAt").ne(null)
                : criteria.and("deletedAt").is(null);
        if (filter.status() != null) {
            criteria.and("status").is(filter.status());
        }
        if (filter.tag() != null && !filter.tag().isBlank()) {
            criteria.and("tags").is(filter.tag().strip().toLowerCase(Locale.ROOT));
        }
        if (filter.language() != null && !filter.language().isBlank()) {
            criteria.and("language").is(filter.language().strip());
        }
        if (filter.kind() == PoemKind.POEM) {
            // Pieces saved before kinds existed have none: they are poems.
            criteria.and("kind").in(java.util.Arrays.asList(null, PoemKind.POEM));
        } else if (filter.kind() != null) {
            criteria.and("kind").is(filter.kind());
        }
        if (filter.ids() != null) {
            criteria.and("_id").in(filter.ids());
        }
        if (filter.forCompanion()) {
            criteria.and("aiExcluded").ne(true);
        }

        Query query = new Query(criteria);
        if (filter.text() != null && !filter.text().isBlank()) {
            Pattern pattern = Pattern.compile(Pattern.quote(filter.text().strip()),
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("title").regex(pattern),
                    Criteria.where("body").regex(pattern)));
        }

        PageRequest pageable = PageRequest.of(page, size, order.sort);
        List<Poem> poems = mongo.find(Query.of(query).with(pageable), Poem.class);
        return PageableExecutionUtils.getPage(poems, pageable,
                () -> mongo.count(Query.of(query).limit(-1).skip(-1), Poem.class));
    }

    /** Tags in use on the owner's poems that are not in the trash, alphabetically. */
    public List<String> tags(String userId) {
        Query query = new Query(Criteria.where("userId").is(userId).and("deletedAt").is(null));
        return mongo.findDistinct(query, "tags", Poem.class, String.class).stream().sorted().toList();
    }
}
