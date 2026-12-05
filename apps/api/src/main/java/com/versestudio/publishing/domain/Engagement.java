package com.versestudio.publishing.domain;

import java.time.Instant;

/** A posted post's numbers, typed in by the writer from Instagram (ADR 0010 §1). Each is null when not given. */
public record Engagement(Integer likes, Integer comments, Integer saves, Integer reach, Instant updatedAt) {

    /** For ranking posts: likes, plus comments and saves weighted as the stronger signals. */
    public int score() {
        return value(likes) + 2 * value(comments) + 3 * value(saves);
    }

    public boolean isEmpty() {
        return likes == null && comments == null && saves == null && reach == null;
    }

    private static int value(Integer n) {
        return n == null ? 0 : n;
    }
}
