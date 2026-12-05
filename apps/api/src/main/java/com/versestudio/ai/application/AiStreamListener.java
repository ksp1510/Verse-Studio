package com.versestudio.ai.application;

/** Receives the reply as it is written. */
@FunctionalInterface
public interface AiStreamListener {

    AiStreamListener IGNORE = delta -> { };

    void onTextDelta(String delta);
}
