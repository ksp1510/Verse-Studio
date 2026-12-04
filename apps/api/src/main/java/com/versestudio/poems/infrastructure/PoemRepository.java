package com.versestudio.poems.infrastructure;

import com.versestudio.poems.domain.Poem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

/** Every lookup is scoped to the owner; listing and search live in {@link PoemSearch}. */
public interface PoemRepository extends MongoRepository<Poem, String> {

    Optional<Poem> findByIdAndUserId(String id, String userId);

    Optional<Poem> findByUserIdAndClientId(String userId, String clientId);

    /** The owner's poems among {@code ids}, trashed ones included; unknown ids are ignored. */
    List<Poem> findByUserIdAndIdIn(String userId, java.util.Collection<String> ids);

    /** Every poem outside the trash. */
    List<Poem> findByUserIdAndDeletedAtIsNull(String userId, Sort sort);

    /** Only id and importId are loaded. Includes poems in the trash. */
    @Query(value = "{ 'userId': ?0, 'importSource': ?1 }", fields = "{ '_id': 1, 'importId': 1 }")
    List<Poem> findImportedIds(String userId, String importSource);
}
