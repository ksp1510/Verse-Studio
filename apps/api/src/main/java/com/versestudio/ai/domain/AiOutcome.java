package com.versestudio.ai.domain;

public enum AiOutcome {
    OK,
    /** The reply stopped at the token limit. */
    TRUNCATED,
    FAILED
}
