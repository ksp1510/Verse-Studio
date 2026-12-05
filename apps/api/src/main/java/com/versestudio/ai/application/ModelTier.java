package com.versestudio.ai.application;

/** Model routing tiers (ADR 0005 §2). Which model each uses is configuration. */
public enum ModelTier {
    /** Conversation turns and titles. */
    EVERYDAY,
    /** Whole-collection reviews and "Think harder". */
    DEEP
}
