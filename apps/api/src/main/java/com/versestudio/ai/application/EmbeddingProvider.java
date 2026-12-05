package com.versestudio.ai.application;

import java.util.List;

/**
 * Turns texts into vectors for meaning search (ADR 0006 §6). The production
 * implementation is {@code OpenAiProvider}; tests use a deterministic fake. Callers go
 * through {@link AiGateway#embed}, which adds the on/off and budget checks and records usage.
 */
public interface EmbeddingProvider {

    /**
     * @return one vector per input, in order, each of {@code dimensions} numbers
     * @throws AiUnavailableException when the provider fails or refuses the request
     */
    Embeddings embed(String model, int dimensions, List<String> inputs);

    record Embeddings(List<float[]> vectors, long inputTokens) {
    }
}
