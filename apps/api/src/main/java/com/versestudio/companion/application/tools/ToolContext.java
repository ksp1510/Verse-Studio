package com.versestudio.companion.application.tools;

/** Where a tool call happens: whose library, and which conversation. */
public record ToolContext(String userId, String conversationId) {
}
