package com.versestudio.sync.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A tombstone: something was deleted for good, so clients holding a copy can
 * drop it (ADR 0004). Kept for {@link #RETENTION_DAYS} days; a client whose
 * cursor is older than that has to start over.
 */
@Document("deletions")
@CompoundIndex(name = "user_deleted_id", def = "{'userId': 1, 'deletedAt': 1, '_id': 1}")
public record Deletion(
        @Id String id,
        String userId,
        Kind kind,
        String itemId,
        @Indexed(name = "expire", expireAfter = "90d") Instant deletedAt) {

    public static final int RETENTION_DAYS = 90;

    public enum Kind {
        POEM,
        COLLECTION
    }
}
