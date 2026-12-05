package com.versestudio.memory.domain;

import java.time.Instant;
import java.util.Locale;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One short statement the companion knows about the writer (ADR 0006 §2).
 *
 * @param conversationId the conversation a suggestion came from; null for the writer's own
 */
@Document("memories")
@CompoundIndex(name = "user_status_updated", def = "{'userId': 1, 'status': 1, 'updatedAt': -1}")
public record Memory(@Id String id, String userId, MemoryKind kind, String text, MemoryStatus status,
                     MemorySource source, String conversationId, Instant createdAt, Instant updatedAt) {

    public static final int MAX_TEXT = 300;

    public Memory with(MemoryKind kind, String text, MemoryStatus status, Instant now) {
        return new Memory(id, userId, kind, text, status, source, conversationId, createdAt, now);
    }

    /** For "already remembered": case, spacing and a final full stop don't matter. */
    public static String normalised(String text) {
        return text.strip().replaceAll("\\s+", " ").replaceAll("[.!。।]+$", "").toLowerCase(Locale.ROOT);
    }
}
