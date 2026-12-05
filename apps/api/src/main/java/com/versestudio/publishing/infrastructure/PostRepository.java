package com.versestudio.publishing.infrastructure;

import com.versestudio.publishing.domain.Post;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

public interface PostRepository extends MongoRepository<Post, String> {

    Optional<Post> findByIdAndUserId(String id, String userId);

    List<Post> findByUserIdOrderByUpdatedAtDesc(String userId);

    @Query(value = "{ 'userId': ?0, 'scheduledAt': { $gte: ?1, $lt: ?2 } }", sort = "{ 'scheduledAt': 1 }")
    List<Post> findScheduled(String userId, Instant from, Instant to);

    List<Post> findByUserIdAndDesignId(String userId, String designId);

    void deleteByUserIdAndPoemId(String userId, String poemId);
}
