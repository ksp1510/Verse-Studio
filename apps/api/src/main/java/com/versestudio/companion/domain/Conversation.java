package com.versestudio.companion.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A conversation with the companion (TDD conversations). Messages are stored separately
 * in {@link ConversationMessage}, never embedded.
 *
 * @param title null until the first reply, when one is made from the exchange
 */
@Document("conversations")
@CompoundIndex(name = "user_updated", def = "{'userId': 1, 'updatedAt': -1}")
@CompoundIndex(name = "user_about_updated", def = "{'userId': 1, 'context.referenceId': 1, 'updatedAt': -1}")
public record Conversation(
        @Id String id,
        String userId,
        String title,
        ConversationContext context,
        int messageCount,
        Instant createdAt,
        Instant updatedAt) {

    public ConversationContext context() {
        return context == null ? ConversationContext.NONE : context;
    }

    public Conversation withTitle(String newTitle, Instant now) {
        return new Conversation(id, userId, newTitle, context, messageCount, createdAt, now);
    }

    public Conversation withContext(ConversationContext newContext, Instant now) {
        return new Conversation(id, userId, title, newContext, messageCount, createdAt, now);
    }

    public Conversation withMessages(int added, Instant now) {
        return new Conversation(id, userId, title, context, messageCount + added, createdAt, now);
    }
}
