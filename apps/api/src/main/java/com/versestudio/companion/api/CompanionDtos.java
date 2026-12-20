package com.versestudio.companion.api;

import com.versestudio.ai.application.AiUsage;
import com.versestudio.companion.domain.ContextType;
import com.versestudio.companion.domain.Conversation;
import com.versestudio.companion.domain.ConversationContext;
import com.versestudio.companion.domain.ConversationMessage;
import com.versestudio.companion.domain.MessageRole;
import com.versestudio.companion.domain.Reference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Request and response bodies for /api/v1/companion. */
public final class CompanionDtos {

    static final int MAX_MESSAGE = 8000;
    static final String UUID = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

    private CompanionDtos() {
    }

    public record ContextBody(@NotNull ContextType type, @Size(max = 64) String referenceId) {

        ConversationContext toContext() {
            return new ConversationContext(type, referenceId);
        }

        static ContextBody from(ConversationContext context) {
            return new ContextBody(context.type(), context.referenceId());
        }
    }

    public record CreateConversationRequest(@Valid ContextBody context) {
    }

    /** Omitted fields are unchanged; a blank title clears it. */
    public record UpdateConversationRequest(@Size(max = 120) String title, @Valid ContextBody context) {
    }

    public record SendMessageRequest(
            @NotBlank @Size(max = MAX_MESSAGE) String message,
            @Pattern(regexp = UUID, message = "must be a UUID") String clientMessageId,
            Boolean thinkHarder) {
    }

    public record SettingsBody(@NotNull Boolean enabled) {
    }

    /** @param imagesAvailable whether design backgrounds can be generated (a Gemini key is set too) */
    public record SettingsResponse(boolean enabled, boolean available, boolean imagesAvailable) {
    }

    public record ConversationResponse(String id, String title, ContextBody context, int messageCount,
                                       Instant createdAt, Instant updatedAt) {

        static ConversationResponse from(Conversation conversation) {
            return new ConversationResponse(conversation.id(), conversation.title(),
                    ContextBody.from(conversation.context()), conversation.messageCount(), conversation.createdAt(),
                    conversation.updatedAt());
        }
    }

    public record ToolUseResponse(String name, String summary) {
    }

    public record MessageResponse(String id, MessageRole role, String content, List<Reference> references,
                                  List<ToolUseResponse> toolUses, String clientMessageId, Instant createdAt) {

        static MessageResponse from(ConversationMessage message) {
            return new MessageResponse(message.id(), message.role(), message.content(), message.references(),
                    message.toolUses().stream().map(t -> new ToolUseResponse(t.name(), t.summary())).toList(),
                    message.clientMessageId(), message.createdAt());
        }
    }

    public record ConversationDetail(ConversationResponse conversation, List<MessageResponse> messages) {
    }

    /** The {@code done} event of a streamed reply. */
    public record TurnDone(ConversationResponse conversation, MessageResponse userMessage, MessageResponse reply,
                           AiUsage usage, boolean replayed) {
    }
}
