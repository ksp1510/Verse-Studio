package com.versestudio.poems.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * An immutable snapshot of a poem's title and body (TDD §6 poem_versions).
 *
 * @param revision the poem revision the text belonged to (for CONFLICT: the
 *                 revision the client had based its edit on)
 * @param label    optional name the writer gave a manual version
 */
@Document("poem_versions")
@CompoundIndex(name = "user_poem_created", def = "{'userId': 1, 'poemId': 1, 'createdAt': -1}")
public record PoemVersion(
        @Id String id,
        String userId,
        String poemId,
        long revision,
        String title,
        String body,
        VersionKind kind,
        String label,
        Instant createdAt) {

    public static PoemVersion of(Poem poem, VersionKind kind, String label, Instant now) {
        return new PoemVersion(null, poem.getUserId(), poem.getId(), poem.getRevision(),
                poem.getTitle(), poem.getBody(), kind, label, now);
    }

    public boolean hasSameText(String otherTitle, String otherBody) {
        return title.equals(otherTitle) && body.equals(otherBody);
    }
}
