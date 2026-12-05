package com.versestudio.ai.application;

import com.versestudio.ai.domain.AiInteraction;
import com.versestudio.ai.domain.AiOutcome;
import com.versestudio.ai.infrastructure.AiUsageLedger;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * The only way the app calls a model (ADR 0005 §1, §2, §8): checks the companion is
 * available and the month's budget isn't spent, picks the model for the tier, and
 * records the call's usage, whether it succeeded or not.
 */
@Service
public class AiGateway {

    private static final Logger log = LoggerFactory.getLogger(AiGateway.class);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final Optional<AiProvider> provider;
    private final AiProperties properties;
    private final AiUsageLedger ledger;
    private final Clock clock;

    public AiGateway(ObjectProvider<AiProvider> provider, AiProperties properties, AiUsageLedger ledger, Clock clock) {
        this.provider = Optional.ofNullable(provider.getIfAvailable());
        this.properties = properties;
        this.ledger = ledger;
        this.clock = clock;
    }

    /** Whether a provider is configured (an OpenAI key is set). */
    public boolean available() {
        return provider.isPresent();
    }

    /**
     * Fails with {@code AI_DISABLED} or {@code AI_BUDGET_REACHED} when a call can't be
     * made. Call before starting a streamed reply, so the error is a normal response.
     */
    public void checkAvailable(String userId) {
        if (provider.isEmpty()) {
            throw new DomainException(ErrorCode.AI_DISABLED, "The companion isn't set up on this server.");
        }
        if (usage(userId).budgetReached()) {
            throw new DomainException(ErrorCode.AI_BUDGET_REACHED,
                    "This month's companion budget has been used. It resets at the start of next month.");
        }
    }

    public AiTurn respond(AiCall call, AiRequest request, AiStreamListener listener) {
        checkAvailable(call.userId());
        ModelSpec model = properties.model(call.tier());
        Instant started = clock.instant();
        try {
            AiTurn turn = provider.orElseThrow().respond(model, request, listener);
            record(call, model, turn.usage(), started, turn.truncated() ? AiOutcome.TRUNCATED : AiOutcome.OK);
            return turn;
        } catch (AiUnavailableException ex) {
            log.warn("Model call failed ({} {}): {}", call.purpose(), model.name(), ex.detail());
            record(call, model, AiUsage.NONE, started, AiOutcome.FAILED);
            throw ex;
        }
    }

    public UsageSummary usage(String userId) {
        YearMonth month = YearMonth.now(clock.withZone(ZoneOffset.UTC));
        Instant from = month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        AiUsageLedger.Totals totals = ledger.since(userId, from);
        BigDecimal budget = properties.monthlyBudgetUsd();
        return new UsageSummary(available(), month, totals.calls(), totals.costUsd(), budget,
                totals.costUsd().compareTo(budget) >= 0);
    }

    /** Estimated cost from the configured prices; zero (with a warning) for a model without a price. */
    BigDecimal cost(String model, AiUsage usage) {
        AiProperties.Price price = properties.prices().get(model);
        if (price == null) {
            log.warn("No price configured for model {}; its usage counts as free against the budget", model);
            return BigDecimal.ZERO;
        }
        long uncached = Math.max(0, usage.inputTokens() - usage.cachedInputTokens());
        return price.input().multiply(BigDecimal.valueOf(uncached))
                .add(price.cachedInput().multiply(BigDecimal.valueOf(usage.cachedInputTokens())))
                .add(price.output().multiply(BigDecimal.valueOf(usage.outputTokens())))
                .divide(MILLION, MathContext.DECIMAL64);
    }

    private void record(AiCall call, ModelSpec model, AiUsage usage, Instant started, AiOutcome outcome) {
        Instant now = clock.instant();
        var interaction = new AiInteraction(null, call.userId(), call.conversationId(), call.purpose(), call.tier(),
                model.name(), usage.inputTokens(), usage.cachedInputTokens(), usage.outputTokens(),
                cost(model.name(), usage), now.toEpochMilli() - started.toEpochMilli(), outcome, now);
        try {
            ledger.record(interaction);
        } catch (RuntimeException ex) {
            // Losing a usage record must not lose the writer's reply.
            log.error("Could not record AI usage for {}", call.purpose(), ex);
        }
    }
}
