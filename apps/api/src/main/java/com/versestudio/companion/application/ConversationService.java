package com.versestudio.companion.application;

import com.versestudio.common.event.ConversationDeletedEvent;
import org.springframework.context.ApplicationEventPublisher;
import com.versestudio.collections.application.CollectionQueryService;
import com.versestudio.common.audit.AuditLogService;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.companion.domain.CompanionSettings;
import com.versestudio.companion.domain.ContextType;
import com.versestudio.companion.domain.Conversation;
import com.versestudio.companion.domain.ConversationContext;
import com.versestudio.companion.domain.ConversationMessage;
import com.versestudio.companion.infrastructure.CompanionSettingsRepository;
import com.versestudio.companion.infrastructure.ConversationRepository;
import com.versestudio.companion.infrastructure.MessageRepository;
import com.versestudio.poems.application.PoemService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** Conversations, their messages, and the companion switch (ADR 0005 §3, §7). */
@Service
public class ConversationService {

    private final ApplicationEventPublisher events;

    static final String CONVERSATION = "Conversation";
    /** Messages returned with a conversation, newest kept. */
    static final int MESSAGES_SHOWN = 200;

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final CompanionSettingsRepository settings;
    private final PoemService poems;
    private final CollectionQueryService collections;
    private final AuditLogService audit;
    private final Clock clock;

    public ConversationService(ConversationRepository conversations, MessageRepository messages,
                               CompanionSettingsRepository settings, PoemService poems,
                               CollectionQueryService collections, AuditLogService audit, Clock clock,
                               ApplicationEventPublisher events) {
        this.events = events;
        this.conversations = conversations;
        this.messages = messages;
        this.settings = settings;
        this.poems = poems;
        this.collections = collections;
        this.audit = audit;
        this.clock = clock;
    }

    public Conversation create(String userId, ConversationContext context) {
        Instant now = Instant.now(clock);
        return conversations.save(new Conversation(null, userId, null, checked(userId, context), 0, now, now));
    }

    /** @param about a poem or collection id: only conversations about it; null for all */
    public Page<Conversation> list(String userId, String about, int page, int size) {
        var pageable = PageRequest.of(page, size);
        return about == null || about.isBlank()
                ? conversations.findByUserIdOrderByUpdatedAtDesc(userId, pageable)
                : conversations.findByUserIdAndContextReferenceIdOrderByUpdatedAtDesc(userId, about, pageable);
    }

    public Conversation get(String userId, String conversationId) {
        return conversations.findByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(CONVERSATION));
    }

    /** In reading order: the newest {@code limit}. */
    public List<ConversationMessage> messages(String conversationId, int limit) {
        List<ConversationMessage> newest = new java.util.ArrayList<>(
                messages.findByConversationIdOrderByCreatedAtDescIdDesc(conversationId, PageRequest.of(0, limit)));
        java.util.Collections.reverse(newest);
        return newest;
    }

    /** Null arguments leave that part unchanged; a blank title clears it. */
    public Conversation update(String userId, String conversationId, String title, ConversationContext context) {
        Conversation conversation = get(userId, conversationId);
        Instant now = Instant.now(clock);
        if (title != null) {
            conversation = conversation.withTitle(title.isBlank() ? null : title.strip(), now);
        }
        if (context != null) {
            conversation = conversation.withContext(checked(userId, context), now);
        }
        return conversations.save(conversation);
    }

    /** Deletes the conversation and every message in it (PRD §5.4: clear history). */
    public void delete(String userId, String conversationId) {
        Conversation conversation = get(userId, conversationId);
        long removed = messages.deleteByConversationId(conversation.id());
        conversations.delete(conversation);
        events.publishEvent(new ConversationDeletedEvent(userId, conversationId));
        audit.record(userId, "conversation.deleted", "conversation", conversationId,
                Map.of("messages", String.valueOf(removed)));
    }

    public boolean enabled(String userId) {
        return settings.findById(userId).map(CompanionSettings::enabled).orElse(true);
    }

    public boolean setEnabled(String userId, boolean enabled) {
        settings.save(new CompanionSettings(userId, enabled, Instant.now(clock)));
        audit.record(userId, enabled ? "companion.enabled" : "companion.disabled", "companion", null, Map.of());
        return enabled;
    }

    public void checkEnabled(String userId) {
        if (!enabled(userId)) {
            throw new DomainException(ErrorCode.AI_DISABLED,
                    "The companion is switched off. Turn it on in Settings → Preferences.");
        }
    }

    /**
     * The poem or collection must be the writer's. A poem kept away from the companion is
     * allowed: the companion is told it can't see it.
     */
    private ConversationContext checked(String userId, ConversationContext context) {
        if (context == null || context.type() == ContextType.NONE) {
            return ConversationContext.NONE;
        }
        if (context.type() == ContextType.POEM) {
            poems.get(userId, context.referenceId());
        } else if (collections.find(userId, context.referenceId()).isEmpty()) {
            throw new ResourceNotFoundException("Collection");
        }
        return context;
    }
}
