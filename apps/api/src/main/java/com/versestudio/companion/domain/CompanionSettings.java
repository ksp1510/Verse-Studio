package com.versestudio.companion.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The writer's companion switch (ADR 0005 §7, TDD preferences.aiAssistance). No record
 * means on. Off: nothing is sent to the AI provider.
 */
@Document("companion_settings")
public record CompanionSettings(@Id String userId, boolean enabled, Instant updatedAt) {
}
