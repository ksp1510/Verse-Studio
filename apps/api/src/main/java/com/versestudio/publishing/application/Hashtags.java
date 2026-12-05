package com.versestudio.publishing.application;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Instagram's rules for hashtags and caption length (PRD PUB-02). */
public final class Hashtags {

    public static final int MAX_HASHTAGS = 30;
    public static final int MAX_CAPTION = 2_200;
    public static final Pattern VALID = Pattern.compile("^[\\p{L}\\p{M}\\p{N}_]{1,100}$");

    private Hashtags() {
    }

    /** Without '#', trimmed, duplicates (ignoring case) dropped; invalid ones kept for the caller to refuse or drop. */
    public static List<String> normalise(List<String> tags) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        for (String raw : tags == null ? List.<String>of() : tags) {
            String tag = raw == null ? "" : raw.strip().replaceFirst("^#+", "");
            if (!tag.isEmpty() && seen.add(tag.toLowerCase(Locale.ROOT))) {
                out.add(tag);
            }
        }
        return out;
    }

    public static boolean valid(String tag) {
        return VALID.matcher(tag).matches();
    }

    /** The text as Instagram shows it: the caption, a blank line, then the hashtags. */
    public static String postText(String caption, List<String> tags) {
        String text = caption.strip();
        if (tags.isEmpty()) {
            return text;
        }
        String line = String.join(" ", tags.stream().map(t -> "#" + t).toList());
        return text.isEmpty() ? line : text + "\n\n" + line;
    }

    public static int length(String text) {
        return text.codePointCount(0, text.length());
    }
}
