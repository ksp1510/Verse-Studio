package com.versestudio.insights.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.versestudio.insights.application.Library.CollectionFact;
import com.versestudio.insights.application.Library.PoemFact;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.publishing.domain.Engagement;
import com.versestudio.publishing.domain.Post;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Insights from a hand-built library at a fixed time (ADR 0010 §2). */
class InsightsCalculatorTest {

    /** Saturday 5 December 2026, 20:00 in India. */
    static final Instant NOW = Instant.parse("2026-12-05T14:30:00Z");
    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    static PoemFact poem(String id, String writtenAt, String language, PoemStatus status, int words, String... tags) {
        Instant at = Instant.parse(writtenAt);
        return new PoemFact(id, "Poem " + id, status, language, List.of(tags), words, at, at, false);
    }

    static Post posted(String poemId, Post.Kind kind, String at, Integer likes, Integer comments, Integer saves) {
        Post post = new Post("u", poemId, "d", kind, null);
        post.markPosted(Instant.parse(at), null);
        if (likes != null || comments != null || saves != null) {
            post.recordEngagement(new Engagement(likes, comments, saves, null, Instant.parse(at)));
        }
        return post;
    }

    static Insights compute(Library library, ZoneId zone) {
        return new InsightsCalculator(library, NOW, zone).compute();
    }

    @Test
    void streaksAreCountedInTheWritersTimeZone() {
        // 19:00 UTC on 3 and 4 December is past midnight in India: the 4th and 5th there.
        List<Instant> versions = List.of(Instant.parse("2026-12-03T19:00:00Z"), Instant.parse("2026-12-04T19:00:00Z"),
                Instant.parse("2026-12-02T10:00:00Z"));
        Library library = new Library(List.of(poem("a", "2026-12-01T10:00:00Z", "en", PoemStatus.DRAFT, 40)), versions,
                List.of(), List.of());

        Insights india = compute(library, INDIA);
        // 1st, 2nd, 4th and 5th December: the gap on the 3rd ends the run; today (the 5th) counts.
        assertThat(india.activity().currentStreak()).isEqualTo(2);
        assertThat(india.activity().longestStreak()).isEqualTo(2);
        assertThat(india.activity().days()).hasSize(365);
        assertThat(india.activity().days().getLast()).isEqualTo(new Insights.Day("2026-12-05", 1));

        Insights utc = compute(library, ZoneOffset.UTC);
        // In UTC it's 1st to 4th in a row, and today (the 5th) without activity yet doesn't break it.
        assertThat(utc.activity().currentStreak()).isEqualTo(4);
        assertThat(utc.activity().longestStreak()).isEqualTo(4);
        assertThat(utc.totals().daysWrittenThisYear()).isEqualTo(4);
    }

    @Test
    void totalsMonthsRhythmAndLanguages() {
        List<PoemFact> poems = List.of(
                poem("a", "2026-12-04T13:00:00Z", "gu", PoemStatus.FINISHED, 100), // Friday 18:30 in India: evening
                poem("b", "2026-11-29T13:00:00Z", "gu", PoemStatus.DRAFT, 50),     // Sunday 18:30 in India: evening
                poem("c", "2026-11-22T14:00:00Z", "en", PoemStatus.REVISING, 30),  // Sunday 19:30: evening
                poem("d", "2025-01-10T03:00:00Z", "hi", PoemStatus.FINISHED, 20)); // more than a year ago
        Insights in = compute(new Library(poems, List.of(), List.of(), List.of()), INDIA);
        assertThat(in.totals()).isEqualTo(new Insights.Totals(4, 1, 1, 2, 200, 3, 0, 0, 3));
        assertThat(in.months()).hasSize(12);
        assertThat(in.months().getLast().month()).isEqualTo("2026-12");
        assertThat(in.months().getLast().poems()).isEqualTo(1);
        assertThat(in.months().get(10)).isEqualTo(new Insights.MonthStat("2026-11", 2, 80));
        // Sunday is index 6, Friday 4; evening is part 3. The poem of 2025 isn't in the last year.
        assertThat(in.rhythm().counts()[6][3]).isEqualTo(2);
        assertThat(in.rhythm().counts()[4][3]).isEqualTo(1);
        assertThat(in.rhythm().total()).isEqualTo(3);
        assertThat(in.languages().getFirst()).isEqualTo(new Insights.LanguageStat("gu", 2, 150));
    }

    @Test
    void risingTagsAreUsedMoreInTheLastNinetyDays() {
        List<PoemFact> poems = new ArrayList<>();
        poems.add(poem("1", "2026-11-01T10:00:00Z", "en", PoemStatus.DRAFT, 1, "Rain", "home"));
        poems.add(poem("2", "2026-11-20T10:00:00Z", "en", PoemStatus.DRAFT, 1, "rain"));
        poems.add(poem("3", "2026-10-01T10:00:00Z", "en", PoemStatus.DRAFT, 1, "home"));
        poems.add(poem("4", "2026-07-01T10:00:00Z", "en", PoemStatus.DRAFT, 1, "home"));
        poems.add(poem("5", "2026-07-02T10:00:00Z", "en", PoemStatus.DRAFT, 1, "home"));
        poems.add(poem("6", "2026-07-03T10:00:00Z", "en", PoemStatus.DRAFT, 1, "home"));
        List<Insights.TagStat> tags = compute(new Library(poems, List.of(), List.of(), List.of()), INDIA).tags();
        assertThat(tags).containsExactly(
                new Insights.TagStat("home", 5, 2, 3, false),
                new Insights.TagStat("Rain", 2, 2, 0, true));
    }

    @Test
    void collectionsPublishingAndTimeline() {
        List<PoemFact> poems = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            poems.add(poem("p" + i, "2026-01-%02dT10:00:00Z".formatted(Math.min(i, 28)), i == 7 ? "gu" : "en",
                    i <= 3 ? PoemStatus.FINISHED : PoemStatus.DRAFT, i == 12 ? 400 : 10));
        }
        List<CollectionFact> collections = List.of(new CollectionFact("c1", "Weather Book",
                List.of("p1", "p2", "p3", "p4", "gone", "p1"), Instant.parse("2026-02-01T00:00:00Z")));
        List<Post> posts = List.of(
                posted("p1", Post.Kind.FEED, "2026-11-01T12:00:00Z", 100, 10, 5),  // score 135
                posted("p7", Post.Kind.FEED, "2026-11-08T12:00:00Z", 300, 20, 30), // score 430
                posted("p2", Post.Kind.STORY, "2026-11-15T12:00:00Z", null, null, null),
                new Post("u", "p3", null, Post.Kind.FEED, null));
        Insights in = compute(new Library(poems, List.of(), collections, posts), INDIA);

        assertThat(in.collections()).containsExactly(new Insights.CollectionStat("c1", "Weather Book", 4, 1, 0, 3, 40));

        Insights.Publishing pub = in.publishing();
        assertThat(pub.posted()).isEqualTo(3);
        assertThat(pub.story()).isEqualTo(1);
        assertThat(pub.withEngagement()).isEqualTo(2);
        assertThat(pub.likes()).isEqualTo(400);
        assertThat(pub.top()).extracting(Insights.TopPost::poemId).containsExactly("p7", "p1");
        assertThat(pub.top().getFirst().title()).isEqualTo("Poem p7");
        assertThat(pub.byLanguage()).containsExactly(new Insights.Average("en", 1, 100, 135),
                new Insights.Average("gu", 1, 300, 430));

        assertThat(in.timeline()).extracting(Insights.Milestone::kind)
                .containsExactly("FIRST_POEM", "FIRST_IN_LANGUAGE", "LONGEST", "COUNT", "COLLECTION", "FIRST_POST");
        assertThat(in.timeline().get(1).text()).isEqualTo("First poem in Gujarati: “Poem p7”");
        assertThat(in.timeline().get(2).text()).isEqualTo("Longest poem: “Poem p12” (400 words)");
        assertThat(in.timeline().getLast().href()).startsWith("/publishing/");
    }
}
