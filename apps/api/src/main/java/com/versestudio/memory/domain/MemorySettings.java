package com.versestudio.memory.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** The writer's *Use memories* switch (PRD MEM-05). No record means on. */
@Document("memory_settings")
public record MemorySettings(@Id String userId, boolean enabled, Instant updatedAt) {
}
