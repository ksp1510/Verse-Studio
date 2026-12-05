package com.versestudio.insights.application;

import com.versestudio.insights.application.Insights.Activity;
import com.versestudio.insights.application.Insights.Average;
import com.versestudio.insights.application.Insights.CollectionStat;
import com.versestudio.insights.application.Insights.Day;
import com.versestudio.insights.application.Insights.LanguageStat;
import com.versestudio.insights.application.Insights.Milestone;
import com.versestudio.insights.application.Insights.MonthStat;
import com.versestudio.insights.application.Insights.Publishing;
import com.versestudio.insights.application.Insights.Rhythm;
import com.versestudio.insights.application.Insights.TagStat;
import com.versestudio.insights.application.Insights.TopPost;
import com.versestudio.insights.application.Insights.Totals;
import com.versestudio.insights.application.Library.CollectionFact;
import com.versestudio.insights.application.Library.PoemFact;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.publishing.domain.Engagement;
import com.versestudio.publishing.domain.Post;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Computes insights from a library (ADR 0010 §2). Pure: the time and the writer's zone are given. */
public final class InsightsCalculator {

    static final int DAYS = 365;
    static final int MONTHS = 12;
    static final int TOP_TAGS = 15;
    static final int TOP_POSTS = 5;
    static final Duration RECENT = Duration.ofDays(90);
    static final int MILESTONE_EVERY = 50;

    private final Library library;
    private final Instant now;
    private final ZoneId zone;
    private final LocalDate today;
    private final Map<String, PoemFact> poemsById;

    public InsightsCalculator(Library library, Instant now, ZoneId zone) {
        this.library = library;
        this.now = now;
        this.zone = zone;
        this.today = LocalDate.ofInstant(now, zone);
        this.poemsById = library.poems().stream().collect(Collectors.toMap(PoemFact::id, Function.identity()));
    }

    public Insights compute() {
        Activity activity = activity();
        Insights insights = new Insights(totals(activity), activity, months(), rhythm(), languages(), tags(),
                collections(), publishing(), timeline(), List.of());
        return new Insights(insights.totals(), activity, insights.months(), insights.rhythm(), insights.languages(),
                insights.tags(), insights.collections(), insights.publishing(), insights.timeline(),
                Noticed.of(this, insights));
    }

    LocalDate day(Instant instant) {
        return LocalDate.ofInstant(instant, zone);
    }

    // ---- totals and activity ----------------------------------------------

    private Totals totals(Activity activity) {
        List<PoemFact> poems = library.poems();
        int thisYear = (int) activeDates().stream().filter(d -> d.getYear() == today.getYear()).count();
        return new Totals(poems.size(), count(poems, PoemStatus.DRAFT), count(poems, PoemStatus.REVISING),
                count(poems, PoemStatus.FINISHED), poems.stream().mapToLong(PoemFact::words).sum(),
                (int) poems.stream().map(PoemFact::language).distinct().count(), library.collections().size(),
                (int) library.posts().stream().filter(p -> p.getStatus() == Post.Status.POSTED).count(), thisYear);
    }

    private static int count(List<PoemFact> poems, PoemStatus status) {
        return (int) poems.stream().filter(p -> p.status() == status).count();
    }

    /** Poems written, poems last edited (on another day) and versions saved, per local day. */
    Map<LocalDate, Integer> activityByDay() {
        Map<LocalDate, Integer> counts = new HashMap<>();
        for (PoemFact p : library.poems()) {
            LocalDate written = day(p.writtenAt());
            counts.merge(written, 1, Integer::sum);
            if (p.updatedAt() != null && !day(p.updatedAt()).equals(written)) {
                counts.merge(day(p.updatedAt()), 1, Integer::sum);
            }
        }
        library.versionTimes().forEach(t -> counts.merge(day(t), 1, Integer::sum));
        return counts;
    }

    Set<LocalDate> activeDates() {
        return activityByDay().keySet();
    }

    private Activity activity() {
        Map<LocalDate, Integer> counts = activityByDay();
        List<Day> days = new ArrayList<>(DAYS);
        int active = 0;
        for (int i = DAYS - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            int n = counts.getOrDefault(date, 0);
            days.add(new Day(date.toString(), n));
            if (n > 0) {
                active++;
            }
        }
        return new Activity(days, currentStreak(counts.keySet()), longestStreak(counts.keySet()), active);
    }

    /** Consecutive days with activity up to today; a today without activity yet doesn't break it. */
    int currentStreak(Set<LocalDate> active) {
        LocalDate day = active.contains(today) ? today : today.minusDays(1);
        int streak = 0;
        while (active.contains(day)) {
            streak++;
            day = day.minusDays(1);
        }
        return streak;
    }

    static int longestStreak(Set<LocalDate> active) {
        int longest = 0;
        for (LocalDate day : new TreeSet<>(active)) {
            if (active.contains(day.minusDays(1))) {
                continue; // not the start of a run
            }
            int run = 0;
            while (active.contains(day.plusDays(run))) {
                run++;
            }
            longest = Math.max(longest, run);
        }
        return longest;
    }

    // ---- months, rhythm --------------------------------------------------------

    private List<MonthStat> months() {
        YearMonth current = YearMonth.from(today);
        Map<YearMonth, int[]> poems = new HashMap<>();
        Map<YearMonth, Long> words = new HashMap<>();
        for (PoemFact p : library.poems()) {
            YearMonth m = YearMonth.from(day(p.writtenAt()));
            poems.computeIfAbsent(m, k -> new int[1])[0]++;
            words.merge(m, (long) p.words(), Long::sum);
        }
        List<MonthStat> out = new ArrayList<>();
        for (int i = MONTHS - 1; i >= 0; i--) {
            YearMonth m = current.minusMonths(i);
            out.add(new MonthStat(m.toString(), poems.containsKey(m) ? poems.get(m)[0] : 0, words.getOrDefault(m, 0L)));
        }
        return out;
    }

    /** Poems written in the last year by weekday (Monday first) and part of the day. */
    Rhythm rhythm() {
        int[][] counts = new int[7][4];
        int total = 0;
        Instant since = now.minus(Duration.ofDays(DAYS));
        for (PoemFact p : library.poems()) {
            if (p.writtenAt().isBefore(since)) {
                continue;
            }
            ZonedDateTime at = p.writtenAt().atZone(zone);
            counts[at.getDayOfWeek().getValue() - 1][at.getHour() / 6]++;
            total++;
        }
        return new Rhythm(counts, total);
    }

    // ---- languages and tags ---------------------------------------------------

    private List<LanguageStat> languages() {
        Map<String, List<PoemFact>> byLanguage = library.poems().stream()
                .collect(Collectors.groupingBy(PoemFact::language, TreeMap::new, Collectors.toList()));
        return byLanguage.entrySet().stream()
                .map(e -> new LanguageStat(e.getKey(), e.getValue().size(),
                        e.getValue().stream().mapToLong(PoemFact::words).sum()))
                .sorted(Comparator.comparingInt(LanguageStat::poems).reversed())
                .toList();
    }

    List<TagStat> tags() {
        Instant recentFrom = now.minus(RECENT);
        Instant previousFrom = recentFrom.minus(RECENT);
        Map<String, int[]> counts = new LinkedHashMap<>(); // poems, recent, previous
        Map<String, String> shown = new HashMap<>();
        for (PoemFact p : library.poems()) {
            for (String tag : new HashSet<>(p.tags())) {
                String key = tag.toLowerCase(Locale.ROOT);
                shown.putIfAbsent(key, tag);
                int[] c = counts.computeIfAbsent(key, k -> new int[3]);
                c[0]++;
                if (!p.writtenAt().isBefore(recentFrom)) {
                    c[1]++;
                } else if (!p.writtenAt().isBefore(previousFrom)) {
                    c[2]++;
                }
            }
        }
        return counts.entrySet().stream()
                .map(e -> new TagStat(shown.get(e.getKey()), e.getValue()[0], e.getValue()[1], e.getValue()[2],
                        e.getValue()[1] >= 2 && e.getValue()[1] > e.getValue()[2]))
                .sorted(Comparator.comparingInt(TagStat::poems).reversed().thenComparing(TagStat::tag))
                .limit(TOP_TAGS)
                .toList();
    }

    // ---- collections and publishing ---------------------------------------------

    List<CollectionStat> collections() {
        List<CollectionStat> out = new ArrayList<>();
        for (CollectionFact c : library.collections()) {
            List<PoemFact> poems = c.poemIds().stream().distinct().map(poemsById::get)
                    .filter(java.util.Objects::nonNull).toList();
            out.add(new CollectionStat(c.id(), c.title(), poems.size(), count(poems, PoemStatus.DRAFT),
                    count(poems, PoemStatus.REVISING), count(poems, PoemStatus.FINISHED),
                    poems.stream().mapToLong(PoemFact::words).sum()));
        }
        out.sort(Comparator.comparing(CollectionStat::title, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    List<Post> posted() {
        return library.posts().stream().filter(p -> p.getStatus() == Post.Status.POSTED && p.getPostedAt() != null)
                .toList();
    }

    Publishing publishing() {
        List<Post> posted = posted();
        List<Post> engaged = posted.stream().filter(p -> p.getEngagement() != null).toList();
        List<TopPost> top = engaged.stream()
                .sorted(Comparator.comparingInt((Post p) -> p.getEngagement().score()).reversed()
                        .thenComparing(Post::getPostedAt, Comparator.reverseOrder()))
                .limit(TOP_POSTS)
                .map(this::topPost)
                .toList();
        return new Publishing(posted.size(), (int) posted.stream().filter(p -> p.getKind() == Post.Kind.FEED).count(),
                (int) posted.stream().filter(p -> p.getKind() == Post.Kind.STORY).count(), engaged.size(),
                sum(engaged, Engagement::likes), sum(engaged, Engagement::comments), sum(engaged, Engagement::saves),
                sum(engaged, Engagement::reach), top,
                averages(engaged, p -> poemsById.containsKey(p.getPoemId()) ? poemsById.get(p.getPoemId()).language() : null),
                averages(engaged, p -> p.getKind().name()));
    }

    TopPost topPost(Post p) {
        Engagement e = p.getEngagement();
        PoemFact poem = poemsById.get(p.getPoemId());
        return new TopPost(p.getId(), p.getPoemId(), poem == null ? "" : poem.title(), p.getKind(), p.getPostedAt(),
                e.likes(), e.comments(), e.saves(), e.reach(), e.score());
    }

    private static long sum(List<Post> posts, Function<Engagement, Integer> value) {
        return posts.stream().map(p -> value.apply(p.getEngagement())).filter(java.util.Objects::nonNull)
                .mapToLong(Integer::longValue).sum();
    }

    private static List<Average> averages(List<Post> engaged, Function<Post, String> key) {
        Map<String, List<Post>> groups = new TreeMap<>();
        for (Post p : engaged) {
            String k = key.apply(p);
            if (k != null) {
                groups.computeIfAbsent(k, x -> new ArrayList<>()).add(p);
            }
        }
        return groups.entrySet().stream()
                .map(e -> new Average(e.getKey(), e.getValue().size(),
                        round(e.getValue().stream().mapToInt(p -> p.getEngagement().likes() == null ? 0 : p.getEngagement().likes()).average().orElse(0)),
                        round(e.getValue().stream().mapToInt(p -> p.getEngagement().score()).average().orElse(0))))
                .toList();
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }

    // ---- timeline -------------------------------------------------------------------

    List<Milestone> timeline() {
        List<Milestone> out = new ArrayList<>();
        List<PoemFact> byWritten = library.poems().stream()
                .sorted(Comparator.comparing(PoemFact::writtenAt).thenComparing(PoemFact::id)).toList();
        Set<String> languagesSeen = new HashSet<>();
        for (int i = 0; i < byWritten.size(); i++) {
            PoemFact p = byWritten.get(i);
            String href = "/write/" + p.id();
            if (i == 0) {
                out.add(new Milestone(p.writtenAt(), "FIRST_POEM", "First poem: " + title(p), href));
            } else if ((i + 1) % MILESTONE_EVERY == 0) {
                out.add(new Milestone(p.writtenAt(), "COUNT", "Poem number " + (i + 1) + ": " + title(p), href));
            }
            if (languagesSeen.add(p.language()) && i > 0) {
                out.add(new Milestone(p.writtenAt(), "FIRST_IN_LANGUAGE",
                        "First poem in " + languageName(p.language()) + ": " + title(p), href));
            }
        }
        byWritten.stream().max(Comparator.comparingInt(PoemFact::words)).filter(p -> p.words() > 0)
                .ifPresent(p -> out.add(new Milestone(p.writtenAt(), "LONGEST",
                        "Longest poem: " + title(p) + " (" + p.words() + " words)", "/write/" + p.id())));
        for (CollectionFact c : library.collections()) {
            out.add(new Milestone(c.createdAt(), "COLLECTION", "Started the collection " + quoted(c.title()),
                    "/collections/" + c.id()));
        }
        posted().stream().min(Comparator.comparing(Post::getPostedAt)).ifPresent(p -> out.add(new Milestone(
                p.getPostedAt(), "FIRST_POST", "First post on Instagram: " + titleOf(p.getPoemId()),
                "/publishing/" + p.getId())));
        out.sort(Comparator.comparing(Milestone::date));
        return out;
    }

    String titleOf(String poemId) {
        PoemFact p = poemsById.get(poemId);
        return p == null ? "a poem" : title(p);
    }

    static String title(PoemFact p) {
        return quoted(p.title().isBlank() ? "Untitled" : p.title());
    }

    static String quoted(String text) {
        return "“" + text + "”";
    }

    static String languageName(String code) {
        return switch (code) {
            case "en" -> "English";
            case "gu" -> "Gujarati";
            case "hi" -> "Hindi";
            case "und" -> "no language set";
            default -> code;
        };
    }

    Library library() {
        return library;
    }

    Instant now() {
        return now;
    }

    ZoneId zone() {
        return zone;
    }

    LocalDate today() {
        return today;
    }

    Map<String, PoemFact> poemsById() {
        return poemsById;
    }
}
