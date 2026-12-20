package com.versestudio.poems.domain;

import java.util.Locale;

/**
 * What kind of writing a piece is. Every piece lives in the poems collection; one saved
 * before kinds existed has no kind stored and is a {@link #POEM}.
 */
public enum PoemKind {
    POEM,
    STORY,
    LETTER,
    ESSAY;

    /** A missing kind is a poem. */
    public static PoemKind orPoem(PoemKind kind) {
        return kind == null ? POEM : kind;
    }

    /** "poem", "story", "letter" or "essay", for prompts and messages. */
    public String noun() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean isProse() {
        return this != POEM;
    }
}
