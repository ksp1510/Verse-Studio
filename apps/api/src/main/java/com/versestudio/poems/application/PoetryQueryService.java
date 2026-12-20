package com.versestudio.poems.application;

import com.versestudio.poems.domain.PoemKind;
import com.versestudio.poems.domain.PoemStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only access to poems for the companion (TDD §3.3, ADR 0005 §5). Everything here
 * leaves out poems in the trash and poems kept away from the companion: they can't be
 * found, read or counted by title, so they can never reach the AI provider.
 */
public interface PoetryQueryService {

    enum Sort { UPDATED, WRITTEN, TITLE }

    /**
     * @param text    words to find in the title or lines (substring, any script); null for any
     * @param poemIds only these poems (e.g. a collection's); null for any
     * @param kind    only this kind of writing; null for any
     */
    record PoemQuery(String text, PoemStatus status, String tag, String language, Collection<String> poemIds,
                     Sort sort, int limit, PoemKind kind) {

        public PoemQuery(String text, PoemStatus status, String tag, String language, Collection<String> poemIds,
                         Sort sort, int limit) {
            this(text, status, tag, language, poemIds, sort, limit, null);
        }
    }

    /** A search result: enough to recognise the poem, not its full text. */
    record PoemBrief(String id, String title, String opening, PoemStatus status, String language, List<String> tags,
                     int lineCount, Instant writtenAt, Instant updatedAt, PoemKind kind) {
    }

    record PoemDetail(String id, String title, String body, PoemStatus status, String language, List<String> tags,
                      int wordCount, Instant writtenAt, Instant updatedAt, PoemKind kind) {
    }

    /**
     * @param privatePoems poems kept away from the companion, counted so totals add up; nothing else about them
     * @param topTags      the most used tags with their counts
     */
    record LibraryOverview(long poems, long privatePoems, Map<String, Long> byStatus, Map<String, Long> byLanguage,
                           Map<String, Long> topTags, Instant firstWritten, Instant lastWritten,
                           Map<String, Long> byKind) {
    }

    List<PoemBrief> search(String userId, PoemQuery query);

    Optional<PoemDetail> find(String userId, String poemId);

    /** Titles of the visible poems among {@code poemIds}; private, trashed and unknown ones are absent. */
    Map<String, String> titles(String userId, Collection<String> poemIds);

    LibraryOverview overview(String userId);

    /** When each visible poem was last changed, by id: what meaning search must keep up with (ADR 0006 §8). */
    Map<String, Instant> visibleEditTimes(String userId);

    /** The visible poems among {@code poemIds}, in no particular order. */
    List<PoemDetail> findAll(String userId, Collection<String> poemIds);

    /** Briefs of the visible poems among {@code poemIds}, in the order given. */
    List<PoemBrief> briefs(String userId, List<String> poemIds);
}
