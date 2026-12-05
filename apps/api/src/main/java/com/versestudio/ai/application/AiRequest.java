package com.versestudio.ai.application;

import java.util.List;

/**
 * One model call, independent of the provider.
 *
 * @param instructions    the system instructions (identity and rules)
 * @param input           the conversation so far, oldest first
 * @param tools           tools the model may call; empty for none
 * @param maxOutputTokens upper bound on the reply, including any reasoning
 */
public record AiRequest(String instructions, List<AiItem> input, List<AiTool> tools, int maxOutputTokens) {

    public AiRequest {
        input = List.copyOf(input);
        tools = List.copyOf(tools);
    }
}
