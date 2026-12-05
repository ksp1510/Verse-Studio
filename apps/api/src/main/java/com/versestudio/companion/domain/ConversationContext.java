package com.versestudio.companion.domain;

/** @param referenceId the poem or collection id; null for {@link ContextType#NONE} */
public record ConversationContext(ContextType type, String referenceId) {

    public static final ConversationContext NONE = new ConversationContext(ContextType.NONE, null);

    public ConversationContext {
        if (type == null || type == ContextType.NONE || referenceId == null || referenceId.isBlank()) {
            type = ContextType.NONE;
            referenceId = null;
        }
    }
}
