package com.versestudio.companion.infrastructure;

import com.versestudio.companion.domain.CompanionSettings;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface CompanionSettingsRepository extends MongoRepository<CompanionSettings, String> {
}
