package com.versestudio.common.audit;

import java.time.Instant;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/** Security-relevant event (TDD §6 audit_logs). Must never hold poem content or secrets. */
@Document("audit_logs")
@CompoundIndex(name = "user_created", def = "{'userId': 1, 'createdAt': -1}")
public record AuditLog(
        @Id String id,
        String userId,
        String action,
        String resourceType,
        String resourceId,
        Map<String, String> metadata,
        String requestId,
        Instant createdAt) {
}
