package com.versestudio.literary.application;

import java.util.Locale;

/**
 * Whether a quote is really in a poem (PRD LIT-02). Spacing and line breaks, curly
 * quotes and a " / " line marker don't matter; the words do.
 */
public final class Quotes {

    private Quotes() {
    }

    public static boolean in(String quote, String text) {
        if (quote == null) {
            return false;
        }
        String wanted = normalise(quote);
        return !wanted.isEmpty() && normalise(text).contains(wanted);
    }

    static String normalise(String text) {
        return text == null ? "" : text
                .replace('‘', '\'').replace('’', '\'').replace('“', '"').replace('”', '"')
                .replace(" / ", " ")
                .replaceAll("\\s+", " ")
                .replaceAll("^[\\s\"'….]+|[\\s\"'…]+$", "")
                .strip()
                .toLowerCase(Locale.ROOT);
    }
}
