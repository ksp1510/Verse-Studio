package com.versestudio.memory.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * What meaning search knows about one poem (ADR 0006 §7): its vector, and enough to tell
 * when it's out of date. Derived data: deleting it loses nothing the poem doesn't hold.
 *
 * @param poemId          the poem's id (one embedding per poem)
 * @param contentHash     SHA-256 of the embedded text with the model and size; same hash, no new call
 * @param sourceUpdatedAt the poem's {@code updatedAt} when this was last checked against it
 */
@Document("poem_embeddings")
public record PoemEmbedding(@Id String poemId, @Indexed String userId, String model, int dimensions,
                            String contentHash, Instant sourceUpdatedAt, float[] vector, Instant updatedAt) {
}
