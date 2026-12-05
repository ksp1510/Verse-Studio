package com.versestudio.memory.application;

import com.versestudio.common.audit.AuditLogService;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.memory.domain.Memory;
import com.versestudio.memory.domain.MemoryKind;
import com.versestudio.memory.domain.MemorySettings;
import com.versestudio.memory.domain.MemorySource;
import com.versestudio.memory.domain.MemoryStatus;
import com.versestudio.memory.infrastructure.MemoryRepository;
import com.versestudio.memory.infrastructure.MemorySettingsRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * The writer's memories (ADR 0006 §2): what they add, what the companion suggests and
 * they accept or dismiss, the switch, and forgetting everything. Audit entries carry ids
 * and kinds, never the text.
 */
@Service
public class MemoryService {

    /** Remembered at once (PRD MEM-01). */
    public static final int LIMIT = 200;
    /** Waiting suggestions per conversation, so a long conversation can't pile them up. */
    public static final int SUGGESTIONS_PER_CONVERSATION = 3;

    /** Published by {@link #forgetEverything}, so meaning search drops what it stored too. */
    public record ForgotEverything(String userId) {
    }

    /** The result of a suggestion: {@code memory} when stored, else why not. */
    public record Suggestion(Optional<Memory> memory, String reason) {
    }

    private final MemoryRepository memories;
    private final MemorySettingsRepository settings;
    private final AuditLogService audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public MemoryService(MemoryRepository memories, MemorySettingsRepository settings, AuditLogService audit,
                         ApplicationEventPublisher events, Clock clock) {
        this.memories = memories;
        this.settings = settings;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    public boolean enabled(String userId) {
        return settings.findById(userId).map(MemorySettings::enabled).orElse(true);
    }

    public boolean setEnabled(String userId, boolean enabled) {
        settings.save(new MemorySettings(userId, enabled, Instant.now(clock)));
        audit.record(userId, enabled ? "memory.enabled" : "memory.disabled", "memory", null, Map.of());
        return enabled;
    }

    /** Newest first. DISMISSED is never listed. */
    public List<Memory> list(String userId, MemoryStatus status, String conversationId) {
        if (status == MemoryStatus.DISMISSED) {
            return List.of();
        }
        return conversationId == null
                ? memories.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, status)
                : memories.findByUserIdAndStatusAndConversationIdOrderByUpdatedAtDesc(userId, status, conversationId);
    }

    /** What the companion is given: remembered memories, or none while memory is off. */
    public List<Memory> forCompanion(String userId) {
        return enabled(userId) ? list(userId, MemoryStatus.ACTIVE, null) : List.of();
    }

    public long count(String userId, MemoryStatus status) {
        return memories.countByUserIdAndStatus(userId, status);
    }

    public Memory add(String userId, MemoryKind kind, String text) {
        checkRoom(userId);
        Instant now = Instant.now(clock);
        Memory saved = memories.save(new Memory(null, userId, kind, clean(text), MemoryStatus.ACTIVE,
                MemorySource.WRITER, null, now, now));
        audit.record(userId, "memory.added", "memory", saved.id(), Map.of("kind", kind.name()));
        return saved;
    }

    /**
     * The companion suggests remembering something. Refused (with a reason it can pass on)
     * when memory is off, the text is already remembered, waiting or was declined, or this
     * conversation already has {@value #SUGGESTIONS_PER_CONVERSATION} waiting.
     */
    public Suggestion suggest(String userId, String conversationId, MemoryKind kind, String text) {
        if (!enabled(userId)) {
            return new Suggestion(Optional.empty(), "The writer has switched memory off.");
        }
        String cleaned = clean(text);
        String key = Memory.normalised(cleaned);
        for (Memory existing : memories.findByUserId(userId)) {
            if (Memory.normalised(existing.text()).equals(key)) {
                return new Suggestion(Optional.empty(), switch (existing.status()) {
                    case ACTIVE -> "This is already remembered.";
                    case SUGGESTED -> "This is already suggested and waiting for the writer.";
                    case DISMISSED -> "The writer declined to remember this before. Don't suggest it again.";
                });
            }
        }
        if (memories.countByUserIdAndStatusAndConversationId(userId, MemoryStatus.SUGGESTED, conversationId)
                >= SUGGESTIONS_PER_CONVERSATION) {
            return new Suggestion(Optional.empty(),
                    "Several suggestions are already waiting in this conversation. Don't suggest more for now.");
        }
        Instant now = Instant.now(clock);
        Memory saved = memories.save(new Memory(null, userId, kind, cleaned, MemoryStatus.SUGGESTED,
                MemorySource.COMPANION, conversationId, now, now));
        audit.record(userId, "memory.suggested", "memory", saved.id(), Map.of("kind", kind.name()));
        return new Suggestion(Optional.of(saved), null);
    }

    /**
     * Changes a memory's kind or text (null: unchanged); {@code accept} turns a suggestion
     * into a remembered memory.
     */
    public Memory update(String userId, String id, MemoryKind kind, String text, boolean accept) {
        Memory memory = visible(userId, id);
        MemoryStatus status = memory.status();
        if (accept && status == MemoryStatus.SUGGESTED) {
            checkRoom(userId);
            status = MemoryStatus.ACTIVE;
        }
        Memory saved = memories.save(memory.with(kind == null ? memory.kind() : kind,
                text == null ? memory.text() : clean(text), status, Instant.now(clock)));
        audit.record(userId, status != memory.status() ? "memory.accepted" : "memory.edited", "memory", id,
                Map.of("kind", saved.kind().name()));
        return saved;
    }

    /** Deletes a memory; a suggestion is dismissed instead, so it isn't suggested again. */
    public void delete(String userId, String id) {
        Memory memory = visible(userId, id);
        if (memory.status() == MemoryStatus.SUGGESTED) {
            memories.save(memory.with(memory.kind(), memory.text(), MemoryStatus.DISMISSED, Instant.now(clock)));
            audit.record(userId, "memory.dismissed", "memory", id, Map.of("kind", memory.kind().name()));
        } else {
            memories.delete(memory);
            audit.record(userId, "memory.deleted", "memory", id, Map.of("kind", memory.kind().name()));
        }
    }

    /** Every memory, suggestion and declined suggestion, and (by event) what meaning search stored. */
    public long forgetEverything(String userId) {
        long deleted = memories.deleteByUserId(userId);
        events.publishEvent(new ForgotEverything(userId));
        audit.record(userId, "memory.forgot_everything", "memory", null, Map.of("deleted", Long.toString(deleted)));
        return deleted;
    }

    private Memory visible(String userId, String id) {
        return memories.findByIdAndUserId(id, userId)
                .filter(m -> m.status() != MemoryStatus.DISMISSED)
                .orElseThrow(() -> new ResourceNotFoundException("Memory"));
    }

    private void checkRoom(String userId) {
        if (memories.countByUserIdAndStatus(userId, MemoryStatus.ACTIVE) >= LIMIT) {
            throw new DomainException(ErrorCode.MEMORY_LIMIT_REACHED,
                    "You have " + LIMIT + " memories, the most the companion keeps. Delete one to add another.");
        }
    }

    private static String clean(String text) {
        String cleaned = text == null ? "" : text.strip().replaceAll("[\\t ]+", " ");
        if (cleaned.isEmpty() || cleaned.length() > Memory.MAX_TEXT) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "A memory needs between 1 and " + Memory.MAX_TEXT + " characters.");
        }
        return cleaned;
    }
}
