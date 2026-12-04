package com.versestudio.common.audit;

import com.versestudio.common.web.RequestIds;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

/**
 * Records audit events. A failure to write an audit entry is logged but never
 * fails the user's action.
 */
@Service
public class AuditLogService {

    private static final Logger log = LoggerFactory.getLogger(AuditLogService.class);

    private final MongoTemplate mongo;
    private final Clock clock;

    public AuditLogService(MongoTemplate mongo, Clock clock) {
        this.mongo = mongo;
        this.clock = clock;
    }

    public void record(String userId, String action, String resourceType, String resourceId,
                       Map<String, String> metadata) {
        AuditLog entry = new AuditLog(null, userId, action, resourceType, resourceId,
                metadata == null ? Map.of() : Map.copyOf(metadata), RequestIds.current(), Instant.now(clock));
        try {
            mongo.insert(entry);
        } catch (RuntimeException ex) {
            log.warn("Could not write audit entry for action {}", action, ex);
        }
    }
}
