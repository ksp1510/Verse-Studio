package com.versestudio.design.infrastructure;

import com.versestudio.design.domain.Design;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface DesignRepository extends MongoRepository<Design, String> {

    Optional<Design> findByIdAndUserId(String id, String userId);

    List<Design> findByUserIdOrderByUpdatedAtDesc(String userId);

    List<Design> findByUserIdAndPoemIdOrderByUpdatedAtDesc(String userId, String poemId);

    void deleteByUserIdAndPoemId(String userId, String poemId);
}
