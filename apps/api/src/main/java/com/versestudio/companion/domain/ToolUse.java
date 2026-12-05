package com.versestudio.companion.domain;

/**
 * A tool the companion ran for a reply, for traceability (PRD §25).
 *
 * @param arguments as the model sent them (search words, ids; never poem text)
 * @param summary   what came back, in a few words ("4 poems"), not the content
 */
public record ToolUse(String name, String arguments, String summary) {
}
