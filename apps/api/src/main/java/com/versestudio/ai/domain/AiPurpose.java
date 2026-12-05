package com.versestudio.ai.domain;

/** Why a model was called, for usage records. */
public enum AiPurpose {
    CONVERSATION_TURN,
    CONVERSATION_TITLE,
    CHECK,
    /** Understanding poems for meaning search. */
    EMBEDDING_INDEX,
    /** A meaning search's words. */
    EMBEDDING_QUERY
}
