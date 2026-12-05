package com.versestudio.literary.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Something the companion proposed in a conversation (ADR 0007 §4): a revision of a poem,
 * or a new poem such as a translation. Nothing changes until the writer applies it.
 *
 * @param poemId          REVISION: the poem it revises; NEW_POEM: the poem it came from, if any
 * @param basedOnRevision REVISION: the poem's revision when it was proposed
 * @param resultPoemId    once applied: the poem changed or created
 */
@Document("proposals")
@CompoundIndex(name = "conversation", def = "{'userId': 1, 'conversationId': 1, 'createdAt': -1}")
public record Proposal(@Id String id, String userId, String conversationId, Kind kind, String poemId, String title,
                       String body, String language, String note, Long basedOnRevision, Status status,
                       String resultPoemId, Instant createdAt, Instant updatedAt) {

    public enum Kind { REVISION, NEW_POEM }

    public enum Status { PENDING, APPLIED, DISMISSED }

    public Proposal with(Status newStatus, String result, Instant now) {
        return new Proposal(id, userId, conversationId, kind, poemId, title, body, language, note, basedOnRevision,
                newStatus, result, createdAt, now);
    }
}
