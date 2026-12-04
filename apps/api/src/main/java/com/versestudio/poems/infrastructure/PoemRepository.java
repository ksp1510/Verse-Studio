package com.versestudio.poems.infrastructure;

import com.versestudio.poems.domain.Poem;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Every lookup is scoped to the owner; listing and search live in {@link PoemSearch}. */
public interface PoemRepository extends MongoRepository<Poem, String> {

    Optional<Poem> findByIdAndUserId(String id, String userId);
}
