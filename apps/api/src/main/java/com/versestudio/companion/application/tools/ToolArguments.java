package com.versestudio.companion.application.tools;

import java.util.Locale;
import tools.jackson.databind.JsonNode;

/** A tool call's arguments, with lenient readers: models sometimes send numbers as strings. */
public final class ToolArguments {

    /** Arguments the model got wrong; the message is shown to the model. */
    public static class Invalid extends RuntimeException {
        public Invalid(String message) {
            super(message);
        }
    }

    private final JsonNode node;

    public ToolArguments(JsonNode node) {
        this.node = node == null ? tools.jackson.databind.node.MissingNode.getInstance() : node;
    }

    /** Trimmed text, or null when absent or blank. */
    public String text(String name) {
        JsonNode value = node.path(name);
        if (value.isNull() || value.isMissingNode()) {
            return null;
        }
        String text = value.isString() ? value.stringValue() : value.toString();
        text = text.strip();
        return text.isEmpty() ? null : text;
    }

    public String required(String name) {
        String value = text(name);
        if (value == null) {
            throw new Invalid("'" + name + "' is required.");
        }
        return value;
    }

    public int number(String name, int fallback, int min, int max) {
        JsonNode value = node.path(name);
        int result = fallback;
        if (value.isIntegralNumber()) {
            result = value.intValue();
        } else if (value.isString()) {
            try {
                result = Integer.parseInt(value.stringValue().strip());
            } catch (NumberFormatException ex) {
                throw new Invalid("'" + name + "' must be a whole number.");
            }
        }
        return Math.clamp(result, min, max);
    }

    /** An enum constant by name, any case; null when absent. */
    public <E extends Enum<E>> E choice(String name, Class<E> type) {
        String value = text(name);
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT).replace(' ', '_'));
        } catch (IllegalArgumentException ex) {
            throw new Invalid("'" + name + "' must be one of " + java.util.Arrays.toString(type.getEnumConstants()) + ".");
        }
    }
}
