package com.versestudio.auth.infrastructure;

import com.versestudio.auth.domain.UserAccount;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

public interface UserAccountRepository extends MongoRepository<UserAccount, String> {

    Optional<UserAccount> findByEmail(String email);

    @Query("{ '_id': ?0 }")
    @Update("{ '$set': { 'lastLoginAt': ?1 } }")
    void updateLastLoginAt(String id, Instant lastLoginAt);
}
