package com.versestudio.ai.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.versestudio.ai.application.ModelTier;
import com.versestudio.ai.domain.AiInteraction;
import com.versestudio.ai.domain.AiOutcome;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.ai.infrastructure.AiUsageLedger;
import com.versestudio.auth.infrastructure.UserAccountRepository;
import com.versestudio.support.IntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;

/** This month's usage, totalled in MongoDB (ADR 0005 §8). No OpenAI key in tests: the companion is off. */
class AiUsageIT extends IntegrationTest {

    @Autowired
    private AiUsageLedger ledger;

    @Autowired
    private UserAccountRepository users;

    @Autowired
    private MongoTemplate mongo;

    private AiInteraction call(String userId, String cost, Instant at) {
        return new AiInteraction(null, userId, null, AiPurpose.CHECK, ModelTier.EVERYDAY, "m", 1, 0, 1,
                new BigDecimal(cost), 5, AiOutcome.OK, at);
    }

    @Test
    void totalsThisMonthsCallsForTheOwnerOnly() throws Exception {
        mongo.dropCollection(AiInteraction.class);
        Session owner = signIn("10.0.9.1");
        String ownerId = users.findByEmail(OWNER_EMAIL).orElseThrow().getId();
        Instant now = Instant.now();
        Instant lastMonth = YearMonth.now(ZoneOffset.UTC).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusSeconds(1);
        ledger.record(call(ownerId, "0.0125", now));
        ledger.record(call(ownerId, "0.0300", now));
        ledger.record(call(ownerId, "5.00", lastMonth));
        ledger.record(call("someone-else", "7.00", now));

        mvc.perform(owner.apply(get("/api/v1/companion/usage")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(false))
                .andExpect(jsonPath("$.data.month").value(YearMonth.now(ZoneOffset.UTC).toString()))
                .andExpect(jsonPath("$.data.calls").value(2))
                .andExpect(jsonPath("$.data.spentUsd").value(0.0425))
                .andExpect(jsonPath("$.data.budgetUsd").value(10))
                .andExpect(jsonPath("$.data.budgetReached").value(false));
    }

    @Test
    void needsSigningIn() throws Exception {
        mvc.perform(get("/api/v1/companion/usage")).andExpect(status().isUnauthorized());
    }
}
