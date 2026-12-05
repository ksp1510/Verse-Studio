package com.versestudio.memory.domain;

public enum MemoryStatus {
    /** Remembered: sent to the companion while memory is on. */
    ACTIVE,
    /** Suggested by the companion, waiting for the writer. Never sent. */
    SUGGESTED,
    /** A suggestion the writer declined: kept only so it isn't suggested again. Never shown or sent. */
    DISMISSED
}
