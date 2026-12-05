package com.versestudio.ai.application;

import com.versestudio.ai.domain.AiPurpose;

/**
 * Who a model call is for and why, for the budget and usage records.
 *
 * @param conversationId null outside a conversation
 */
public record AiCall(String userId, String conversationId, AiPurpose purpose, ModelTier tier) {
}
