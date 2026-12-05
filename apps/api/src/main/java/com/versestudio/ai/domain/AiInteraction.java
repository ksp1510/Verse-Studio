package com.versestudio.ai.domain;

import com.versestudio.ai.application.ModelTier;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

/**
 * One model call, for usage and the monthly budget (ADR 0005 §8, TDD ai_interactions).
 * Never holds prompt or reply text: that lives in the conversation, which the writer can delete.
 *
 * @param conversationId null for calls outside a conversation
 * @param costUsd        estimate from the configured prices
 */
@Document("ai_interactions")
@CompoundIndex(name = "user_created", def = "{'userId': 1, 'createdAt': -1}")
public record AiInteraction(
        @Id String id,
        String userId,
        String conversationId,
        AiPurpose purpose,
        ModelTier tier,
        String model,
        long inputTokens,
        long cachedInputTokens,
        long outputTokens,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal costUsd,
        long durationMs,
        AiOutcome outcome,
        Instant createdAt) {
}
