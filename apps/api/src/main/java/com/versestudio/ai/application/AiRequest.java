package com.versestudio.ai.application;

import java.util.List;
import java.util.Map;

/**
 * One model call, independent of the provider.
 *
 * @param instructions    the system instructions (identity and rules)
 * @param input           the conversation so far, oldest first
 * @param tools           tools the model may call; empty for none
 * @param maxOutputTokens upper bound on the reply, including any reasoning
 * @param responseSchema  when set, the reply is JSON matching this schema (ADR 0007 §1); null for text
 */
public record AiRequest(String instructions, List<AiItem> input, List<AiTool> tools, int maxOutputTokens,
                        ResponseSchema responseSchema) {

    /**
     * A JSON Schema the reply must match. Strict: every property listed in {@code required},
     * {@code additionalProperties: false} on every object.
     */
    public record ResponseSchema(String name, Map<String, Object> schema) {
    }

    public AiRequest {
        input = List.copyOf(input);
        tools = List.copyOf(tools);
    }

    /** A text reply. */
    public AiRequest(String instructions, List<AiItem> input, List<AiTool> tools, int maxOutputTokens) {
        this(instructions, input, tools, maxOutputTokens, null);
    }
}
