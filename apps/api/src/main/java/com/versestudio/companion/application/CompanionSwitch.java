package com.versestudio.companion.application;

import com.versestudio.memory.application.CompanionAccess;
import org.springframework.stereotype.Component;

/** Tells the memory module whether the writer's companion is on (nothing is sent while it's off). */
@Component
class CompanionSwitch implements CompanionAccess {

    private final ConversationService conversations;

    CompanionSwitch(ConversationService conversations) {
        this.conversations = conversations;
    }

    @Override
    public boolean allows(String userId) {
        return conversations.enabled(userId);
    }
}
