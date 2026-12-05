package com.versestudio.ai.application;

/**
 * A language model provider (ADR 0005 §1). The only production implementation is
 * {@code OpenAiProvider}; tests use a scripted fake. Callers go through
 * {@link AiGateway}, which adds the on/off and budget checks and records usage.
 */
public interface AiProvider {

    /**
     * Runs one model call. Text is streamed to {@code listener} as it arrives; tool
     * calls are returned, not run: the caller runs them and calls again with the results.
     *
     * @throws AiUnavailableException when the provider fails, times out or refuses the request
     */
    AiTurn respond(ModelSpec model, AiRequest request, AiStreamListener listener);
}
