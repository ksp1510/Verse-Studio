package com.versestudio.sync.application;

import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

/**
 * Where a client is in the change feed: a position (time, id) per stream.
 * Opaque to clients. Positions only move forward, so a change is sent once
 * unless the client retries the same cursor.
 */
public record SyncCursor(Position poems, Position collections, Position deletions) {

    /**
     * Items are ordered by (time, id). With an id, the position is just after
     * that item; with an empty id, it is the start of {@code time} (everything
     * at or after it is still to come).
     */
    public record Position(Instant time, String id) {

        static final Position START = new Position(Instant.EPOCH, "");
    }

    public static final SyncCursor START = new SyncCursor(Position.START, Position.START, Position.START);
    private static final String VERSION = "v1";

    public String encode() {
        String raw = String.join("|", VERSION,
                String.valueOf(poems.time().toEpochMilli()), poems.id(),
                String.valueOf(collections.time().toEpochMilli()), collections.id(),
                String.valueOf(deletions.time().toEpochMilli()), deletions.id());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** {@code null} or blank means "from the beginning". */
    public static SyncCursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return START;
        }
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor.strip()), StandardCharsets.UTF_8)
                    .split("\\|", -1);
            if (parts.length != 7 || !VERSION.equals(parts[0])) {
                throw new IllegalArgumentException("unknown cursor format");
            }
            return new SyncCursor(position(parts[1], parts[2]), position(parts[3], parts[4]),
                    position(parts[5], parts[6]));
        } catch (IllegalArgumentException ex) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Unreadable sync cursor.");
        }
    }

    private static Position position(String millis, String id) {
        return new Position(Instant.ofEpochMilli(Long.parseLong(millis)), id);
    }
}
