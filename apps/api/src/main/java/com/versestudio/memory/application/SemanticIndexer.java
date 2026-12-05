package com.versestudio.memory.application;

import com.versestudio.auth.domain.UserAccount;
import com.versestudio.auth.infrastructure.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps meaning search current in the background (ADR 0006 §8): every minute, each
 * writer's new and changed poems are embedded and removed ones dropped. Tests switch it
 * off ({@code verse.memory.indexer.enabled=false}) and refresh directly.
 */
@Component
@ConditionalOnProperty(name = "verse.memory.indexer.enabled", havingValue = "true", matchIfMissing = true)
class SemanticIndexer {

    /** Poems embedded per writer per run, so a large first import is spread over a few minutes. */
    static final int PER_RUN = 500;

    private static final Logger log = LoggerFactory.getLogger(SemanticIndexer.class);

    private final SemanticIndex index;
    private final UserAccountRepository users;

    SemanticIndexer(SemanticIndex index, UserAccountRepository users) {
        this.index = index;
        this.users = users;
    }

    @Scheduled(initialDelayString = "${verse.memory.indexer.initial-delay:30s}",
            fixedDelayString = "${verse.memory.indexer.interval:60s}")
    void run() {
        for (UserAccount user : users.findAll()) {
            try {
                var done = index.refresh(user.getId(), PER_RUN);
                if (done.embedded() > 0 || done.removed() > 0) {
                    log.info("Meaning search: {} poems understood, {} removed, {} waiting",
                            done.embedded(), done.removed(), done.waiting());
                }
            } catch (RuntimeException ex) {
                log.warn("Meaning search index update failed", ex);
            }
        }
    }
}
