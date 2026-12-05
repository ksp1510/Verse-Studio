package com.versestudio.companion.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One message (TDD conversation_messages).
 *
 * @param clientMessageId the browser's id for a writer's message, so a retried send can't make two
 * @param replyTo         for a reply: the id of the writer's message it answers
 * @param model           for a reply: which model wrote it
 */
@Document("conversation_messages")
@CompoundIndexes({
    @CompoundIndex(name = "conversation_created", def = "{'conversationId': 1, 'createdAt': 1, '_id': 1}"),
    @CompoundIndex(name = "conversation_client", def = "{'conversationId': 1, 'clientMessageId': 1}", unique = true,
            partialFilter = "{'clientMessageId': {'$exists': true}}"),
    @CompoundIndex(name = "reply_to", def = "{'replyTo': 1}", partialFilter = "{'replyTo': {'$exists': true}}")
})
public record ConversationMessage(
        @Id String id,
        String conversationId,
        String userId,
        MessageRole role,
        String content,
        List<Reference> references,
        List<ToolUse> toolUses,
        String model,
        String clientMessageId,
        String replyTo,
        Instant createdAt) {

    public List<Reference> references() {
        return references == null ? List.of() : references;
    }

    public List<ToolUse> toolUses() {
        return toolUses == null ? List.of() : toolUses;
    }
}
