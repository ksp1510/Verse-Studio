package com.versestudio.memory.infrastructure;

import com.versestudio.memory.domain.MemorySettings;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface MemorySettingsRepository extends MongoRepository<MemorySettings, String> {
}
