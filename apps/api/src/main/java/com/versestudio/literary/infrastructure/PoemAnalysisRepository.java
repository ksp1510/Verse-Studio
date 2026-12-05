package com.versestudio.literary.infrastructure;

import com.versestudio.literary.domain.PoemAnalysis;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PoemAnalysisRepository extends MongoRepository<PoemAnalysis, String> {

    Optional<PoemAnalysis> findByPoemIdAndUserId(String poemId, String userId);
}
