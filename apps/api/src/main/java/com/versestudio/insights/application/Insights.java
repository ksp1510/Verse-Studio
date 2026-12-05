package com.versestudio.insights.application;

import com.versestudio.publishing.domain.Post;
import java.time.Instant;
import java.util.List;

/** Creative Insights (PRD INS-02 to INS-10), as the API returns them. */
public record Insights(Totals totals, Activity activity, List<MonthStat> months, Rhythm rhythm,
                       List<LanguageStat> languages, List<TagStat> tags, List<CollectionStat> collections,
                       Publishing publishing, List<Milestone> timeline, List<Observation> noticed) {

    public record Totals(int poems, int draft, int revising, int finished, long words, int languages,
                         int collections, int posted, int daysWrittenThisYear) {
    }

    /** {@code days}: the last 365 days, oldest first, as local dates (yyyy-mm-dd). */
    public record Activity(List<Day> days, int currentStreak, int longestStreak, int activeDays) {
    }

    public record Day(String date, int count) {
    }

    public record MonthStat(String month, int poems, long words) {
    }

    /** {@code counts[weekday][part]}: Monday first; night, morning, afternoon, evening. Poems of the last year. */
    public record Rhythm(int[][] counts, int total) {
    }

    public record LanguageStat(String language, int poems, long words) {
    }

    public record TagStat(String tag, int poems, int recent, int previous, boolean rising) {
    }

    public record CollectionStat(String id, String title, int poems, int draft, int revising, int finished,
                                 long words) {
    }

    public record Publishing(int posted, int feed, int story, int withEngagement, long likes, long comments,
                             long saves, long reach, List<TopPost> top, List<Average> byLanguage,
                             List<Average> byKind) {
    }

    public record TopPost(String id, String poemId, String title, Post.Kind kind, Instant postedAt, Integer likes,
                          Integer comments, Integer saves, Integer reach, int score) {
    }

    /** Over posts with engagement: how many, and their average likes and score. */
    public record Average(String key, int posts, double likes, double score) {
    }

    public record Milestone(Instant date, String kind, String text, String href) {
    }

    public record Observation(String kind, String text, String href) {
    }
}
