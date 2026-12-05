package com.versestudio.literary.infrastructure;

import com.versestudio.literary.domain.InspirationSet;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface InspirationSetRepository extends MongoRepository<InspirationSet, String> {

    Optional<InspirationSet> findFirstByUserIdOrderByCreatedAtDesc(String userId);

    List<InspirationSet> findByUserIdOrderByCreatedAtDesc(String userId);
}
