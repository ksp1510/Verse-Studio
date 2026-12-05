package com.versestudio.companion.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.ModelTier;
import com.versestudio.companion.domain.ContextType;
import com.versestudio.companion.domain.ConversationContext;
import com.versestudio.companion.domain.ConversationMessage;
import com.versestudio.companion.domain.MessageRole;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompanionRulesTest {

    private final ModelRouter router = new ModelRouter();
    private static final ConversationContext COLLECTION = new ConversationContext(ContextType.COLLECTION, "c1");

    @Test
    void everydayModelUnlessThinkingHarderOrReviewingACollection() {
        assertThat(router.tier(false, ConversationContext.NONE, "Find my poems about rain")).isEqualTo(ModelTier.EVERYDAY);
        assertThat(router.tier(true, ConversationContext.NONE, "Find my poems about rain")).isEqualTo(ModelTier.DEEP);
        assertThat(router.tier(false, COLLECTION, "Please review this")).isEqualTo(ModelTier.DEEP);
        assertThat(router.tier(false, ConversationContext.NONE, "Review my latest collection")).isEqualTo(ModelTier.DEEP);
        assertThat(router.tier(false, COLLECTION, "What's the first poem?")).isEqualTo(ModelTier.EVERYDAY);
        assertThat(router.tier(false, ConversationContext.NONE, "Review this poem")).isEqualTo(ModelTier.EVERYDAY);
    }

    private static ConversationMessage message(MessageRole role, String text) {
        return new ConversationMessage("id", "conv", "u", role, text, List.of(), List.of(), null, null, null,
                Instant.EPOCH);
    }

    @Test
    void historyKeepsTheNewestTurnsWithinTheBudget() {
        List<ConversationMessage> history = new ArrayList<>();
        String long1 = "a".repeat(ContextAssembler.HISTORY_CHARS / 2);
        history.add(message(MessageRole.USER, "oldest " + long1));
        history.add(message(MessageRole.ASSISTANT, "older " + long1));
        history.add(message(MessageRole.USER, "recent"));
        history.add(message(MessageRole.ASSISTANT, "recent answer"));

        List<AiItem> input = ContextAssembler.input(history, "now");

        assertThat(input).first().isEqualTo(new AiItem.AssistantMessage("older " + long1));
        assertThat(input).endsWith(new AiItem.UserMessage("recent"), new AiItem.AssistantMessage("recent answer"),
                new AiItem.UserMessage("now"));
        assertThat(input).hasSize(4);
    }

    @Test
    void theNewMessageIsAlwaysSent() {
        assertThat(ContextAssembler.input(List.of(), "x".repeat(ContextAssembler.HISTORY_CHARS * 2)))
                .hasSize(1);
    }
}
