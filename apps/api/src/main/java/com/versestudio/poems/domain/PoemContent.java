package com.versestudio.poems.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Everything the writer edits on a poem, normalized: null text becomes empty,
 * line endings become \n, tags are trimmed, lower-cased and de-duplicated.
 * {@code aiExcluded} ("Keep away from the companion", ADR 0005 §7) is null when
 * the client didn't send it: a new poem is then visible, an edited one unchanged.
 * {@code kind} is null in the same way: a new piece is then a poem, an edited one keeps its kind.
 */
public record PoemContent(String title, String body, String language, PoemStatus status, List<String> tags,
                          Boolean aiExcluded, PoemKind kind) {

    public PoemContent(String title, String body, String language, PoemStatus status, List<String> tags) {
        this(title, body, language, status, tags, null, null);
    }

    public PoemContent(String title, String body, String language, PoemStatus status, List<String> tags,
                       Boolean aiExcluded) {
        this(title, body, language, status, tags, aiExcluded, null);
    }

    public PoemContent {
        title = title == null ? "" : title.strip();
        body = body == null ? "" : body.replace("\r\n", "\n").replace('\r', '\n');
        language = language == null || language.isBlank() ? null : language.strip();
        status = status == null ? PoemStatus.DRAFT : status;
        tags = normalizeTags(tags);
    }

    static List<String> normalizeTags(List<String> tags) {
        if (tags == null) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String tag : tags) {
            if (tag != null && !tag.isBlank()) {
                unique.add(tag.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT));
            }
        }
        return List.copyOf(unique);
    }
}
