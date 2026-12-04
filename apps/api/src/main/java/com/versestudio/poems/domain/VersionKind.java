package com.versestudio.poems.domain;

/** Why a version was saved. */
public enum VersionKind {
    /** Taken automatically before an edit, at most once per interval. */
    AUTO,
    /** Saved by the writer, optionally with a label. */
    MANUAL,
    /** The text as it was just before an older version was restored. */
    BEFORE_RESTORE,
    /** An edit that lost a revision conflict, kept so nothing is lost. */
    CONFLICT
}
