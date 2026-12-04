package com.versestudio.collections.infrastructure;

import com.versestudio.collections.domain.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface CollectionRepository extends MongoRepository<Collection, String> {

    Optional<Collection> findByIdAndUserId(String id, String userId);

    Optional<Collection> findByUserIdAndClientId(String userId, String clientId);

    Page<Collection> findByUserIdOrderByUpdatedAtDesc(String userId, Pageable pageable);

    /** Collections that contain the poem. */
    List<Collection> findByUserIdAndSectionsPoemIdsOrderByTitleAsc(String userId, String poemId);
}
