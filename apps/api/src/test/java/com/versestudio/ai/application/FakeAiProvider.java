package com.versestudio.ai.application;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;

/**
 * A scripted {@link AiProvider} so tests never call OpenAI (ADR 0005, Testing). Queue what
 * each call should do; every request is kept for assertions on exactly what was sent.
 */
public class FakeAiProvider implements AiProvider {

    public record Received(ModelSpec model, AiRequest request) {
    }

    private final Deque<Function<AiStreamListener, AiTurn>> script = new ArrayDeque<>();
    private final List<Received> received = new ArrayList<>();
    private AiUsage usage = new AiUsage(100, 0, 20);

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

    public void reset() {
        script.clear();
        received.clear();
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
}
