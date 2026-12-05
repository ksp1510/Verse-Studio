package com.versestudio.insights.application;

import static com.versestudio.insights.application.InsightsCalculatorTest.INDIA;
import static com.versestudio.insights.application.InsightsCalculatorTest.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.versestudio.insights.application.Insights.Observation;
import com.versestudio.insights.application.Library.CollectionFact;
import com.versestudio.insights.application.Library.PoemFact;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.publishing.domain.Engagement;
import com.versestudio.publishing.domain.Post;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Each Noticed rule fires when it should and stays quiet otherwise (ADR 0010 §3). */
class NoticedTest {

    static Instant daysAgo(double days) {
        return NOW.minus(Duration.ofMinutes((long) (days * 24 * 60)));
    }

    static PoemFact poem(String id, Instant written, Instant updated, PoemStatus status, String... tags) {
        return new PoemFact(id, "Poem " + id, status, "en", List.of(tags), 10, written, updated, false);
    }

    static PoemFact poem(String id, double daysAgo) {
        return poem(id, daysAgo(daysAgo), daysAgo(daysAgo), PoemStatus.FINISHED);
    }

    static List<Observation> noticed(List<PoemFact> poems, List<CollectionFact> collections, List<Post> posts) {
        return new InsightsCalculator(new Library(poems, List.of(), collections, posts), NOW, INDIA).compute().noticed();
    }

    static List<String> kinds(List<Observation> noticed) {
        return noticed.stream().map(Observation::kind).toList();
    }

    static Post posted(double daysAgo, Integer likes) {
        Post post = new Post("u", "p1", "d", Post.Kind.FEED, null);
        post.markPosted(daysAgo(daysAgo), null);
        if (likes != null) {
            post.recordEngagement(new Engagement(likes, 0, 0, null, NOW));
        }
        return post;
    }

    @Test
    void aQuietLibraryNoticesNothing() {
        assertThat(noticed(List.of(), List.of(), List.of())).isEmpty();
        assertThat(noticed(List.of(poem("p1", 1)), List.of(), List.of())).isEmpty();
    }

    @Test
    void aStaleDraftAndAGap() {
        List<Observation> found = noticed(List.of(
                poem("old", daysAgo(200), Instant.parse("2026-03-10T10:00:00Z"), PoemStatus.DRAFT),
                poem("older", daysAgo(300), daysAgo(100), PoemStatus.REVISING),
                poem("finished", daysAgo(300), daysAgo(300), PoemStatus.FINISHED)), List.of(), List.of());
        assertThat(kinds(found)).containsExactly("GAP", "STALE_DRAFT");
        assertThat(found.get(0).text()).startsWith("It's been 14 weeks since you last wrote.");
        assertThat(found.get(1).text())
                .isEqualTo("“Poem old” hasn't been touched since March 2026, and one other draft has been waiting too.");
        assertThat(found.get(1).href()).isEqualTo("/write/old");
    }

    @Test
    void aStreakAndARhythmAndARisingTag() {
        List<PoemFact> poems = new ArrayList<>();
        // Ten poems on Sunday evenings (India) over ten weeks, tagged rain; and one each of the last three days.
        Instant sundayEvening = Instant.parse("2026-11-29T13:30:00Z");
        for (int i = 0; i < 10; i++) {
            Instant at = sundayEvening.minus(Duration.ofDays(7L * i));
            poems.add(poem("s" + i, at, at, PoemStatus.FINISHED, "rain"));
        }
        for (int i = 0; i < 3; i++) {
            poems.add(poem("d" + i, i));
        }
        List<Observation> found = noticed(poems, List.of(), List.of());
        assertThat(kinds(found)).containsExactly("STREAK", "RISING_TAG", "RHYTHM");
        assertThat(found.get(0).text()).isEqualTo("You've written on 3 days in a row.");
        assertThat(found.get(1).text()).isEqualTo("You've been writing about rain lately: 10 poems in the last three months.");
        assertThat(found.get(1).href()).isEqualTo("/library?tag=rain");
        assertThat(found.get(2).text()).isEqualTo("You write most often on Sunday evenings.");
    }

    @Test
    void aCollectionNearlyFinished() {
        List<PoemFact> poems = List.of(poem("a", 1), poem("b", 1), poem("c", 1),
                poem("d", daysAgo(1), daysAgo(1), PoemStatus.DRAFT));
        CollectionFact book = new CollectionFact("c1", "Weather Book", List.of("a", "b", "c", "d"), NOW);
        CollectionFact small = new CollectionFact("c2", "Tiny", List.of("a", "d"), NOW);
        List<Observation> found = noticed(poems, List.of(book, small), List.of());
        assertThat(found).extracting(Observation::text).containsExactly("“Weather Book” is nearly there: one poem left to finish.");
    }

    @Test
    void publishingObservations() {
        Post due = new Post("u", "p1", null, Post.Kind.FEED, daysAgo(0.1));
        List<Observation> found = noticed(List.of(poem("p1", 1)), List.of(),
                List.of(due, posted(10, 900), posted(20, 100), posted(30, 120), posted(5, null)));
        assertThat(kinds(found)).containsExactly("POSTS_DUE", "TOP_POST", "MISSING_ENGAGEMENT");
        assertThat(found.get(0).text()).isEqualTo("A post is due to go out.");
        assertThat(found.get(1).text()).isEqualTo("The post of “Poem p1” reached people more than twice as much as your others (900 likes).");

        // Posted lately, nothing due or planned in the next week; no stand-out post.
        found = noticed(List.of(poem("p1", 1)), List.of(), List.of(posted(10, 100), posted(20, 110), posted(30, 120),
                new Post("u", "p1", null, Post.Kind.FEED, NOW.plus(Duration.ofDays(9)))));
        assertThat(kinds(found)).containsExactly("NOTHING_PLANNED");
        found = noticed(List.of(poem("p1", 1)), List.of(), List.of(posted(10, 100),
                new Post("u", "p1", null, Post.Kind.FEED, NOW.plus(Duration.ofDays(3)))));
        assertThat(kinds(found)).isEmpty();
    }

    @Test
    void atMostFiveTheMostRelevantFirst() {
        List<PoemFact> poems = new ArrayList<>(List.of(poem("old", daysAgo(400), daysAgo(400), PoemStatus.DRAFT)));
        Post due = new Post("u", "old", null, Post.Kind.FEED, daysAgo(1));
        List<Observation> found = noticed(poems, List.of(new CollectionFact("c", "C", List.of(), NOW)),
                List.of(due, posted(10, 900), posted(20, 100), posted(30, 120), posted(5, null)));
        assertThat(found).hasSizeLessThanOrEqualTo(5);
        assertThat(kinds(found).getFirst()).isEqualTo("POSTS_DUE");
        assertThat(kinds(found)).contains("GAP", "STALE_DRAFT");
    }
}
