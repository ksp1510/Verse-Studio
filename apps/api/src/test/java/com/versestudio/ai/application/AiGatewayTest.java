package com.versestudio.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.versestudio.ai.domain.AiInteraction;
import com.versestudio.ai.domain.AiOutcome;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.ai.infrastructure.AiUsageLedger;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

class AiGatewayTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private static final AiCall CALL = new AiCall("user-1", "conv-1", AiPurpose.CONVERSATION_TURN, ModelTier.EVERYDAY);
    private static final AiRequest REQUEST = new AiRequest("Be kind.", List.of(new AiItem.UserMessage("Hi")), List.of(), 1000);

    private final AiProperties properties = new AiProperties(
            new AiProperties.OpenAi("key", "https://example.invalid", Duration.ofSeconds(5), 0),
            new AiProperties.Models(new AiProperties.Tier("cheap-model", "low"), new AiProperties.Tier("deep-model", " ")),
            Map.of("cheap-model", new AiProperties.Price(new BigDecimal("1.00"), new BigDecimal("0.05"), new BigDecimal("5.00")),
                    "embed-model", new AiProperties.Price(new BigDecimal("0.02"), BigDecimal.ZERO, BigDecimal.ZERO)),
            new BigDecimal("10"), 4000, new AiProperties.Embeddings("embed-model", 8));
    private final AiUsageLedger ledger = mock(AiUsageLedger.class);
    private final FakeAiProvider provider = new FakeAiProvider();

    private AiGateway gateway(AiProvider provider) {
        var beans = new StaticListableBeanFactory();
        if (provider != null) {
            beans.addBean("provider", provider);
        }
        return new AiGateway(beans.getBeanProvider(AiProvider.class), beans.getBeanProvider(EmbeddingProvider.class),
                beans.getBeanProvider(ImageProvider.class), properties, ledger, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void spent(String usd) {
        when(ledger.since(eq("user-1"), any())).thenReturn(new AiUsageLedger.Totals(3, new BigDecimal(usd)));
    }

    @BeforeEach
    void nothingSpent() {
        spent("0");
    }

    @Test
    void withoutAProviderTheCompanionIsOff() {
        var gateway = gateway(null);
        assertThat(gateway.available()).isFalse();
        assertThat(gateway.usage("user-1").available()).isFalse();
        assertThatThrownBy(() -> gateway.respond(CALL, REQUEST, AiStreamListener.IGNORE))
                .isInstanceOfSatisfying(DomainException.class, ex -> assertThat(ex.code()).isEqualTo(ErrorCode.AI_DISABLED));
    }

    @Test
    void stopsOnceTheMonthsBudgetIsSpent() {
        spent("10.00");
        assertThatThrownBy(() -> gateway(provider).respond(CALL, REQUEST, AiStreamListener.IGNORE))
                .isInstanceOfSatisfying(DomainException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.AI_BUDGET_REACHED));
        assertThat(provider.received()).isEmpty();
    }

    @Test
    void usesTheTiersModelAndRecordsTheCostWithoutAnyText() {
        provider.usage(new AiUsage(3000, 2000, 500)).reply("Hello there");
        StringBuilder streamed = new StringBuilder();

        AiTurn turn = gateway(provider).respond(CALL, REQUEST, streamed::append);

        assertThat(turn.text()).isEqualTo("Hello there").isEqualTo(streamed.toString());
        assertThat(provider.received().getFirst().model()).isEqualTo(new ModelSpec("cheap-model", "low"));
        var saved = ArgumentCaptor.forClass(AiInteraction.class);
        verify(ledger).record(saved.capture());
        AiInteraction record = saved.getValue();
        assertThat(record.userId()).isEqualTo("user-1");
        assertThat(record.conversationId()).isEqualTo("conv-1");
        assertThat(record.model()).isEqualTo("cheap-model");
        assertThat(record.outcome()).isEqualTo(AiOutcome.OK);
        assertThat(record.inputTokens()).isEqualTo(3000);
        assertThat(record.cachedInputTokens()).isEqualTo(2000);
        // 1000 uncached × $1 + 2000 cached × $0.05 + 500 out × $5, per million
        assertThat(record.costUsd()).isEqualByComparingTo("0.0036");
    }

    @Test
    void aBlankEffortMeansTheModelsDefault() {
        provider.reply("ok");
        gateway(provider).respond(new AiCall("user-1", null, AiPurpose.CHECK, ModelTier.DEEP), REQUEST,
                AiStreamListener.IGNORE);
        assertThat(provider.received().getFirst().model()).isEqualTo(new ModelSpec("deep-model", null));
    }

    @Test
    void recordsAFailedCallAndPassesTheFailureOn() {
        provider.fail();
        assertThatThrownBy(() -> gateway(provider).respond(CALL, REQUEST, AiStreamListener.IGNORE))
                .isInstanceOfSatisfying(DomainException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
        var saved = ArgumentCaptor.forClass(AiInteraction.class);
        verify(ledger).record(saved.capture());
        assertThat(saved.getValue().outcome()).isEqualTo(AiOutcome.FAILED);
        assertThat(saved.getValue().costUsd()).isEqualByComparingTo("0");
    }

    @Test
    void aModelWithoutAPriceCostsNothingRatherThanFailing() {
        assertThat(gateway(provider).cost("unknown", new AiUsage(1000, 0, 1000))).isEqualByComparingTo("0");
    }

    @Test
    void theBudgetCoversTheCurrentUtcMonth() {
        spent("2.50");
        UsageSummary usage = gateway(provider).usage("user-1");
        verify(ledger).since("user-1", Instant.parse("2026-12-01T00:00:00Z"));
        assertThat(usage.month()).hasToString("2026-12");
        assertThat(usage.calls()).isEqualTo(3);
        assertThat(usage.spentUsd()).isEqualByComparingTo("2.50");
        assertThat(usage.budgetReached()).isFalse();
    }

    private static final AiCall EMBED = new AiCall("user-1", null, AiPurpose.EMBEDDING_INDEX, null);

    @Test
    void embedsAndRecordsTheCostOfTheInputOnly() {
        List<float[]> vectors = gateway(provider).embed(EMBED, List.of("rain on tin", "dry earth"));

        assertThat(vectors).hasSize(2).allSatisfy(v -> assertThat(v).hasSize(8));
        var saved = ArgumentCaptor.forClass(AiInteraction.class);
        verify(ledger).record(saved.capture());
        assertThat(saved.getValue().purpose()).isEqualTo(AiPurpose.EMBEDDING_INDEX);
        assertThat(saved.getValue().model()).isEqualTo("embed-model");
        assertThat(saved.getValue().inputTokens()).isEqualTo(5);
        assertThat(saved.getValue().costUsd()).isEqualByComparingTo("0.0000001");
    }

    @Test
    void embeddingNeedsAProviderAndBudget() {
        assertThatThrownBy(() -> gateway(null).embed(EMBED, List.of("x")))
                .isInstanceOfSatisfying(DomainException.class, ex -> assertThat(ex.code()).isEqualTo(ErrorCode.AI_DISABLED));
        spent("10");
        assertThatThrownBy(() -> gateway(provider).embed(EMBED, List.of("x")))
                .isInstanceOfSatisfying(DomainException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.AI_BUDGET_REACHED));
        assertThat(provider.embedded()).isEmpty();
    }

    @Test
    void aFailedEmbeddingIsRecordedAndRethrown() {
        provider.failEmbeddings();
        assertThatThrownBy(() -> gateway(provider).embed(EMBED, List.of("x"))).isInstanceOf(AiUnavailableException.class);
        var saved = ArgumentCaptor.forClass(AiInteraction.class);
        verify(ledger).record(saved.capture());
        assertThat(saved.getValue().outcome()).isEqualTo(AiOutcome.FAILED);
    }
}
