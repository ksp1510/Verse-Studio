package com.versestudio.poems.infrastructure;

import com.versestudio.poems.domain.PoemVersion;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PoemVersionRepository extends MongoRepository<PoemVersion, String> {

    Page<PoemVersion> findByUserIdAndPoemIdOrderByCreatedAtDesc(String userId, String poemId, Pageable pageable);

    Optional<PoemVersion> findFirstByUserIdAndPoemIdOrderByCreatedAtDesc(String userId, String poemId);

    Optional<PoemVersion> findByIdAndUserIdAndPoemId(String id, String userId, String poemId);

    long deleteByUserIdAndPoemId(String userId, String poemId);
}
