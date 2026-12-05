package com.versestudio.companion.infrastructure;

import com.versestudio.companion.domain.Conversation;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ConversationRepository extends MongoRepository<Conversation, String> {

    Optional<Conversation> findByIdAndUserId(String id, String userId);

    Page<Conversation> findByUserIdOrderByUpdatedAtDesc(String userId, Pageable pageable);

    Page<Conversation> findByUserIdAndContextReferenceIdOrderByUpdatedAtDesc(String userId, String referenceId,
                                                                             Pageable pageable);
}
