package com.versestudio.ai.application;

import java.util.Map;

/**
 * A tool the model may call.
 *
 * @param parameters a JSON Schema object for the arguments
 */
public record AiTool(String name, String description, Map<String, Object> parameters) {

    public AiTool {
        parameters = Map.copyOf(parameters);
    }
}
