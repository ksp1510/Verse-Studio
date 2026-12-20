package com.versestudio.ai.domain;

/** Why a model was called, for usage records. */
public enum AiPurpose {
    CONVERSATION_TURN,
    CONVERSATION_TITLE,
    CHECK,
    /** Understanding poems for meaning search. */
    EMBEDDING_INDEX,
    /** A meaning search's words. */
    EMBEDDING_QUERY,
    /** A structured reading of one poem (ADR 0007 §3). */
    POEM_ANALYSIS,
    /** Writing prompts for the Inspiration page (ADR 0007 §5). */
    INSPIRATION,
    /** Lines, template and colours for a design (ADR 0008 §4). */
    DESIGN_SUGGESTION,
    /** A background image for a design: its prompt (OpenAI) and the image (Gemini). */
    DESIGN_BACKGROUND,
    /** An Instagram caption and hashtags for a post (ADR 0009 §2). */
    CAPTION_SUGGESTION,
    /** A reflection on the writer's month, from their insights (ADR 0010 §4). */
    INSIGHTS_REFLECTION
}
