package com.versestudio.ai.application;

/** An item of conversation sent to or returned by a model. */
public sealed interface AiItem {

    /** Something the writer said. */
    record UserMessage(String text) implements AiItem {
    }

    /** Something the companion said earlier. */
    record AssistantMessage(String text) implements AiItem {
    }

    /**
     * The model asking to run a tool.
     *
     * @param arguments the arguments as a JSON object, unvalidated
     */
    record ToolCall(String callId, String name, String arguments) implements AiItem {
    }

    /** A tool's answer, as JSON, sent back for the {@link ToolCall} with the same id. */
    record ToolResult(String callId, String output) implements AiItem {
    }

    /**
     * A provider-specific item (for example, the model's encrypted reasoning) that must
     * be sent back unchanged within the same turn. Never stored or shown.
     */
    record ProviderItem(Object value) implements AiItem {
    }
}
