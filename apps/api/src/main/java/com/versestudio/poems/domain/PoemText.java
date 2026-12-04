package com.versestudio.poems.domain;

/** Text measurements shared by poems and versions. Script-agnostic: words are whitespace-separated. */
public final class PoemText {

    static final int EXCERPT_LINES = 3;
    static final int EXCERPT_CHARS = 200;

    private PoemText() {
    }

    public static int wordCount(String body) {
        String trimmed = body == null ? "" : body.strip();
        return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
    }

    /** Non-blank lines; stanza breaks are not lines. */
    public static int lineCount(String body) {
        if (body == null) {
            return 0;
        }
        return (int) body.lines().filter(line -> !line.isBlank()).count();
    }

    /** The first few non-blank lines, joined with newlines, cut at a code-point boundary. */
    public static String excerpt(String body) {
        if (body == null) {
            return "";
        }
        String joined = String.join("\n", body.lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .limit(EXCERPT_LINES)
                .toList());
        if (joined.codePointCount(0, joined.length()) <= EXCERPT_CHARS) {
            return joined;
        }
        int end = joined.offsetByCodePoints(0, EXCERPT_CHARS);
        return joined.substring(0, end).stripTrailing() + "…";
    }
}
