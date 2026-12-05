package com.versestudio.ai.application;

/**
 * Tokens used by one model call.
 *
 * @param inputTokens       all input tokens, including cached ones
 * @param cachedInputTokens the part of the input served from the provider's prompt cache
 * @param outputTokens      output tokens, including reasoning
 */
public record AiUsage(long inputTokens, long cachedInputTokens, long outputTokens) {

    public static final AiUsage NONE = new AiUsage(0, 0, 0);

    public AiUsage plus(AiUsage other) {
        return new AiUsage(inputTokens + other.inputTokens, cachedInputTokens + other.cachedInputTokens,
                outputTokens + other.outputTokens);
    }
}
