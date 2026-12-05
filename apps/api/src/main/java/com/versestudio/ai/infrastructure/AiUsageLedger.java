package com.versestudio.ai.infrastructure;

import com.versestudio.ai.domain.AiInteraction;
import java.math.BigDecimal;
import java.time.Instant;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Component;

/** Stores usage records and totals them for the budget. */
@Component
public class AiUsageLedger {

    private final MongoTemplate mongo;

    public AiUsageLedger(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public void record(AiInteraction interaction) {
        mongo.insert(interaction);
    }

    public record Totals(long calls, BigDecimal costUsd) {
        static final Totals NONE = new Totals(0, BigDecimal.ZERO);
    }

    /** Calls and estimated cost since {@code from} (inclusive). */
    public Totals since(String userId, Instant from) {
        var aggregation = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("userId").is(userId).and("createdAt").gte(from)),
                Aggregation.group().count().as("calls").sum("costUsd").as("cost"));
        Document result = mongo.aggregate(aggregation, AiInteraction.class, Document.class).getUniqueMappedResult();
        if (result == null) {
            return Totals.NONE;
        }
        Object cost = result.get("cost");
        BigDecimal total = cost instanceof Decimal128 decimal ? decimal.bigDecimalValue() : BigDecimal.ZERO;
        return new Totals(((Number) result.get("calls")).longValue(), total);
    }
}
