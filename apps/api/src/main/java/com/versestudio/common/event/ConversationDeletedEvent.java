package com.versestudio.common.event;

/** A companion conversation was deleted; modules holding anything from it delete it too. */
public record ConversationDeletedEvent(String userId, String conversationId) {
}
