package com.versestudio.memory.infrastructure;

import com.versestudio.memory.domain.Memory;
import com.versestudio.memory.domain.MemoryStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface MemoryRepository extends MongoRepository<Memory, String> {

    List<Memory> findByUserIdAndStatusOrderByUpdatedAtDesc(String userId, MemoryStatus status);

    List<Memory> findByUserIdAndStatusAndConversationIdOrderByUpdatedAtDesc(String userId, MemoryStatus status,
                                                                            String conversationId);

    List<Memory> findByUserId(String userId);

    long countByUserIdAndStatus(String userId, MemoryStatus status);

    long countByUserIdAndStatusAndConversationId(String userId, MemoryStatus status, String conversationId);

    Optional<Memory> findByIdAndUserId(String id, String userId);

    long deleteByUserId(String userId);
}
