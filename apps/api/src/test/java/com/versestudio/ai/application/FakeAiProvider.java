package com.versestudio.ai.application;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.function.Function;

/**
 * A scripted {@link AiProvider} so tests never call OpenAI (ADR 0005, Testing). Queue what
 * each call should do; every request is kept for assertions on exactly what was sent.
 */
public class FakeAiProvider implements AiProvider, EmbeddingProvider {

    public record Received(ModelSpec model, AiRequest request) {
    }

    private final Deque<Function<AiStreamListener, AiTurn>> script = new ArrayDeque<>();
    private final List<Received> received = new ArrayList<>();
    private AiUsage usage = new AiUsage(100, 0, 20);
    private final List<String> embedded = new ArrayList<>();
    private boolean embeddingsFail;
    private static final Pattern WORD = Pattern.compile("\\p{L}+");

    /** The next call streams {@code text} in two pieces and finishes. */
    public FakeAiProvider reply(String text) {
        script.add(listener -> {
            int half = text.length() / 2;
            listener.onTextDelta(text.substring(0, half));
            listener.onTextDelta(text.substring(half));
            return new AiTurn(text, List.of(), List.of(new AiItem.AssistantMessage(text)), usage, false);
        });
        return this;
    }

    /** The next call asks for tools to be run. */
    public FakeAiProvider callTools(AiItem.ToolCall... calls) {
        script.add(listener -> new AiTurn("", List.of(calls), List.of(calls), usage, false));
        return this;
    }

    /** The next call fails as if OpenAI were down. */
    public FakeAiProvider fail() {
        script.add(listener -> {
            throw new AiUnavailableException("scripted failure", null);
        });
        return this;
    }

    public FakeAiProvider usage(AiUsage usage) {
        this.usage = usage;
        return this;
    }

    public List<Received> received() {
        return received;
    }

    /** Every text sent for embedding, in order. */
    public List<String> embedded() {
        return embedded;
    }

    /** Embedding calls fail as if OpenAI were down, until reset. */
    public FakeAiProvider failEmbeddings() {
        embeddingsFail = true;
        return this;
    }

    public void reset() {
        script.clear();
        received.clear();
        embedded.clear();
        embeddingsFail = false;
        usage = new AiUsage(100, 0, 20);
    }

    @Override
    public AiTurn respond(ModelSpec model, AiRequest request, AiStreamListener listener) {
        received.add(new Received(model, request));
        var next = script.poll();
        if (next == null) {
            throw new AssertionError("FakeAiProvider: no scripted response left for call " + received.size());
        }
        return next.apply(listener);
    }

    /**
     * A bag of words: each word (any script, any case) adds to one of {@code dimensions}
     * slots, so texts that share words are similar and texts that don't are not.
     */
    @Override
    public Embeddings embed(String model, int dimensions, List<String> inputs) {
        if (embeddingsFail) {
            throw new AiUnavailableException("scripted embedding failure", null);
        }
        embedded.addAll(inputs);
        List<float[]> vectors = new ArrayList<>();
        long tokens = 0;
        for (String input : inputs) {
            float[] vector = new float[dimensions];
            Matcher words = WORD.matcher(input.toLowerCase(Locale.ROOT));
            while (words.find()) {
                vector[Math.floorMod(words.group().hashCode(), dimensions)] += 1;
                tokens++;
            }
            vectors.add(vector);
        }
        return new Embeddings(vectors, tokens);
    }
}
