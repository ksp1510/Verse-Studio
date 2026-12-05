package com.versestudio.ai.application;

/**
 * Which model to call and how hard it should think.
 *
 * @param name            the provider's model name, from configuration
 * @param reasoningEffort the provider's reasoning effort ("low", "medium"...), or null for its default
 */
public record ModelSpec(String name, String reasoningEffort) {
}
