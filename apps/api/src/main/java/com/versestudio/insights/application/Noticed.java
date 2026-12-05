package com.versestudio.insights.application;

import com.versestudio.insights.application.Insights.CollectionStat;
import com.versestudio.insights.application.Insights.Observation;
import com.versestudio.insights.application.Insights.TagStat;
import com.versestudio.insights.application.Library.PoemFact;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.publishing.domain.Post;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Noticed (ADR 0010 §3): a few observations from the writer's own data, by fixed rules,
 * the most relevant first. No model is involved.
 */
final class Noticed {

    static final int MAX = 5;
    static final Duration STALE = Duration.ofDays(60);
    static final int GAP_DAYS = 14;
    static final int STREAK_DAYS = 3;
    static final int RHYTHM_MIN_POEMS = 8;
    static final double RHYTHM_SHARE = 0.25;
    static final double NEAR_FINISHED = 0.75;
    static final int NEAR_MIN_POEMS = 4;
    static final Duration RECENTLY_POSTED = Duration.ofDays(60);
    static final Duration TOP_WINDOW = Duration.ofDays(90);
    static final Duration ENGAGEMENT_AFTER = Duration.ofDays(3);

    static final String[] WEEKDAYS = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};
    static final String[] PARTS = {"nights", "mornings", "afternoons", "evenings"};

    private record Weighted(int weight, Observation observation) {
    }

    private final InsightsCalculator calc;
    private final Insights insights;
    private final Instant now;
    private final List<Weighted> found = new ArrayList<>();

    private Noticed(InsightsCalculator calc, Insights insights) {
        this.calc = calc;
        this.insights = insights;
        this.now = calc.now();
    }

    static List<Observation> of(InsightsCalculator calc, Insights insights) {
        Noticed n = new Noticed(calc, insights);
        n.postsDue();
        n.gap();
        n.staleDraft();
        n.topPost();
        n.streak();
        n.collectionNear();
        n.risingTag();
        n.nothingPlanned();
        n.rhythm();
        n.missingEngagement();
        return n.found.stream().sorted(Comparator.comparingInt(Weighted::weight).reversed()).limit(MAX)
                .map(Weighted::observation).toList();
    }

    private void add(int weight, String kind, String text, String href) {
        found.add(new Weighted(weight, new Observation(kind, text, href)));
    }

    private List<Post> open() {
        return calc.library().posts().stream().filter(p -> p.getStatus() != Post.Status.POSTED).toList();
    }

    void postsDue() {
        long due = open().stream().filter(p -> p.getScheduledAt() != null && !p.getScheduledAt().isAfter(now)).count();
        if (due > 0) {
            add(80, "POSTS_DUE", due == 1 ? "A post is due to go out." : due + " posts are due to go out.", "/publishing");
        }
    }

    void gap() {
        if (calc.library().poems().isEmpty()) {
            return;
        }
        Optional<LocalDate> last = calc.activeDates().stream().filter(d -> !d.isAfter(calc.today()))
                .max(Comparator.naturalOrder());
        long days = last.map(d -> ChronoUnit.DAYS.between(d, calc.today())).orElse(Long.MAX_VALUE);
        if (days >= GAP_DAYS && days != Long.MAX_VALUE) {
            long weeks = days / 7;
            add(70, "GAP", "It's been " + (weeks == 2 ? "two" : weeks == 3 ? "three" : String.valueOf(weeks))
                    + " weeks since you last wrote. No pressure: the drafts are waiting when you are.", "/library");
        }
    }

    void staleDraft() {
        List<PoemFact> stale = calc.library().poems().stream()
                .filter(p -> p.status() != PoemStatus.FINISHED && p.updatedAt().isBefore(now.minus(STALE)))
                .sorted(Comparator.comparing(PoemFact::updatedAt))
                .toList();
        if (stale.isEmpty()) {
            return;
        }
        PoemFact oldest = stale.getFirst();
        String since = oldest.updatedAt().atZone(calc.zone())
                .format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        String others = stale.size() == 1 ? "" : stale.size() == 2 ? ", and one other draft has been waiting too"
                : ", and " + (stale.size() - 1) + " other drafts have been waiting too";
        add(60, "STALE_DRAFT", InsightsCalculator.title(oldest) + " hasn't been touched since " + since + others + ".",
                "/write/" + oldest.id());
    }

    void topPost() {
        List<Post> recent = calc.posted().stream()
                .filter(p -> p.getEngagement() != null && p.getPostedAt().isAfter(now.minus(TOP_WINDOW)))
                .sorted(Comparator.comparingInt((Post p) -> p.getEngagement().score()).reversed())
                .toList();
        if (recent.size() < 3) {
            return;
        }
        Post best = recent.getFirst();
        double others = recent.stream().skip(1).mapToInt(p -> p.getEngagement().score()).average().orElse(0);
        if (others > 0 && best.getEngagement().score() >= 2 * others) {
            Integer likes = best.getEngagement().likes();
            add(55, "TOP_POST", "The post of " + calc.titleOf(best.getPoemId()) + " reached people more than twice as much as your others"
                    + (likes == null ? "." : " (" + likes + " likes)."), "/publishing/" + best.getId());
        }
    }

    void streak() {
        int streak = insights.activity().currentStreak();
        if (streak >= STREAK_DAYS) {
            add(50, "STREAK", "You've written on " + streak + " days in a row.", null);
        }
    }

    void collectionNear() {
        insights.collections().stream()
                .filter(c -> c.poems() >= NEAR_MIN_POEMS && c.finished() < c.poems()
                        && c.finished() >= NEAR_FINISHED * c.poems())
                .max(Comparator.comparingDouble((CollectionStat c) -> (double) c.finished() / c.poems()))
                .ifPresent(c -> {
                    int left = c.poems() - c.finished();
                    add(45, "COLLECTION_NEAR", InsightsCalculator.quoted(c.title()) + " is nearly there: "
                            + (left == 1 ? "one poem" : left + " poems") + " left to finish.", "/collections/" + c.id());
                });
    }

    void risingTag() {
        insights.tags().stream().filter(TagStat::rising).max(Comparator.comparingInt(TagStat::recent))
                .ifPresent(t -> add(40, "RISING_TAG", "You've been writing about " + t.tag() + " lately: " + t.recent()
                        + " poems in the last three months.",
                        "/library?tag=" + URLEncoder.encode(t.tag(), StandardCharsets.UTF_8)));
    }

    void nothingPlanned() {
        boolean postedLately = calc.posted().stream().anyMatch(p -> p.getPostedAt().isAfter(now.minus(RECENTLY_POSTED)));
        boolean planned = open().stream().anyMatch(p -> p.getScheduledAt() != null
                && p.getScheduledAt().isBefore(now.plus(Duration.ofDays(7))));
        if (postedLately && !planned) {
            add(35, "NOTHING_PLANNED", "Nothing is planned to post in the next week.", "/calendar");
        }
    }

    void rhythm() {
        int[][] counts = insights.rhythm().counts();
        int total = insights.rhythm().total();
        int bestDay = 0;
        int bestPart = 0;
        for (int d = 0; d < 7; d++) {
            for (int p = 0; p < 4; p++) {
                if (counts[d][p] > counts[bestDay][bestPart]) {
                    bestDay = d;
                    bestPart = p;
                }
            }
        }
        if (total >= RHYTHM_MIN_POEMS && counts[bestDay][bestPart] >= RHYTHM_SHARE * total) {
            add(30, "RHYTHM", "You write most often on " + WEEKDAYS[bestDay] + " " + PARTS[bestPart] + ".", null);
        }
    }

    void missingEngagement() {
        long missing = calc.posted().stream()
                .filter(p -> p.getEngagement() == null && p.getPostedAt().isBefore(now.minus(ENGAGEMENT_AFTER)))
                .count();
        if (missing > 0) {
            add(25, "MISSING_ENGAGEMENT", (missing == 1 ? "A posted post doesn't" : missing + " posted posts don't")
                    + " have their likes yet: add them to see what reached people.", "/publishing");
        }
    }
}
