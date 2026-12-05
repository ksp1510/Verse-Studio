package com.versestudio.ai.application;

import java.util.List;

/**
 * What one model call produced.
 *
 * @param text      the reply text (may be empty when the model only called tools)
 * @param toolCalls tools the model wants run, in order
 * @param output    everything the model produced, to send back as input when continuing the turn
 * @param usage     tokens used by this call
 * @param truncated true when the reply stopped at the token limit
 */
public record AiTurn(String text, List<AiItem.ToolCall> toolCalls, List<AiItem> output, AiUsage usage,
                     boolean truncated) {

    public AiTurn {
        toolCalls = List.copyOf(toolCalls);
        output = List.copyOf(output);
    }
}
