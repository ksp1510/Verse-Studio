package com.versestudio.sync.infrastructure;

import com.versestudio.sync.domain.Deletion;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface DeletionRepository extends MongoRepository<Deletion, String> {
}
