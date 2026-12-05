package com.versestudio.companion.infrastructure;

import com.versestudio.companion.domain.ConversationMessage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface MessageRepository extends MongoRepository<ConversationMessage, String> {

    /** Newest first; reverse for reading order. */
    List<ConversationMessage> findByConversationIdOrderByCreatedAtDescIdDesc(String conversationId, Pageable pageable);

    Optional<ConversationMessage> findByConversationIdAndClientMessageId(String conversationId, String clientMessageId);

    Optional<ConversationMessage> findFirstByReplyTo(String messageId);

    long deleteByConversationId(String conversationId);
}
