package com.versestudio.ai.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Companion AI settings under {@code verse.ai} (ADR 0005 §1, §2, §8).
 *
 * @param openai           connection to OpenAI; no key means the companion is switched off
 * @param models           which model each tier uses; nothing else names a model
 * @param prices           price per million tokens, by model name, for usage estimates and the budget
 * @param monthlyBudgetUsd once this month's estimated spend reaches this, the companion stops until next month
 * @param maxOutputTokens  upper bound on one model call's output, including reasoning
 * @param embeddings       the model for meaning search (ADR 0006 §6)
 */
@ConfigurationProperties("verse.ai")
public record AiProperties(
        @DefaultValue OpenAi openai,
        @DefaultValue Models models,
        @DefaultValue Map<String, Price> prices,
        @DefaultValue("10") BigDecimal monthlyBudgetUsd,
        @DefaultValue("4000") int maxOutputTokens,
        @DefaultValue Embeddings embeddings) {

    /**
     * @param apiKey     secret; from {@code VERSE_OPENAI_API_KEY}, never committed
     * @param baseUrl    the API address; changed only by tests
     * @param timeout    how long one call may take before the writer is told to try again
     * @param maxRetries retries for connection failures and rate limits, done by the SDK
     */
    public record OpenAi(String apiKey, @DefaultValue("https://api.openai.com/v1") String baseUrl,
                         @DefaultValue("90s") Duration timeout, @DefaultValue("2") int maxRetries) {

        public boolean configured() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    public record Models(@DefaultValue Tier everyday, @DefaultValue Tier deep) {
    }

    /** @param reasoningEffort blank for the model's default */
    public record Tier(String model, String reasoningEffort) {
    }

    /** @param dimensions the provider shortens vectors to this many numbers */
    public record Embeddings(@DefaultValue("text-embedding-3-small") String model,
                             @DefaultValue("512") int dimensions) {
    }

    /** US dollars per million tokens. */
    public record Price(BigDecimal input, BigDecimal cachedInput, BigDecimal output) {
    }

    public ModelSpec model(ModelTier tier) {
        Tier chosen = tier == ModelTier.DEEP ? models.deep() : models.everyday();
        String effort = chosen.reasoningEffort() == null || chosen.reasoningEffort().isBlank()
                ? null : chosen.reasoningEffort();
        return new ModelSpec(chosen.model(), effort);
    }
}
