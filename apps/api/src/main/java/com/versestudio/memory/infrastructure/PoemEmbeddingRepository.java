package com.versestudio.memory.infrastructure;

import com.versestudio.memory.domain.PoemEmbedding;
import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PoemEmbeddingRepository extends MongoRepository<PoemEmbedding, String> {

    List<PoemEmbedding> findByUserId(String userId);

    long deleteByUserId(String userId);
}
