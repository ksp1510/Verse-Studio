package com.versestudio.insights.application;

import com.versestudio.ai.application.AiCall;
import com.versestudio.ai.application.AiGateway;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiRequest;
import com.versestudio.ai.application.AiStreamListener;
import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.ModelTier;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.insights.application.Library.PoemFact;
import com.versestudio.memory.application.CompanionAccess;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * A reflection on the writer's last 30 days (ADR 0010 §4): the everyday model is given numbers
 * and the titles of poems visible to the companion, never poem text. Nothing is stored.
 */
@Service
public class ReflectionService {

    static final Duration MONTH = Duration.ofDays(30);

    public record Reflection(String reflection) {
    }

    private final InsightsService insights;
    private final CompanionAccess companion;
    private final AiGateway gateway;
    private final JsonMapper json;
    private final String instructions;
    private final AiRequest.ResponseSchema schema;

    public ReflectionService(InsightsService insights, CompanionAccess companion, AiGateway gateway, JsonMapper json) {
        this.insights = insights;
        this.companion = companion;
        this.gateway = gateway;
        this.json = json;
        this.instructions = resource("insights/reflection.md");
        this.schema = new AiRequest.ResponseSchema("insights_reflection",
                json.readValue(resource("insights/reflection.schema.json"), new TypeReference<Map<String, Object>>() { }));
    }

    public Reflection reflect(String userId, ZoneId zone) {
        if (!companion.allows(userId)) {
            throw new DomainException(ErrorCode.AI_DISABLED,
                    "The companion is switched off. Turn it on in Settings → Preferences.");
        }
        InsightsCalculator calc = insights.calculator(userId, zone);
        Insights all = calc.compute();
        var turn = gateway.respond(new AiCall(userId, null, AiPurpose.INSIGHTS_REFLECTION, ModelTier.EVERYDAY),
                new AiRequest(instructions, List.of(new AiItem.UserMessage(json.writeValueAsString(month(calc, all)))),
                        List.of(), 1_500, schema),
                AiStreamListener.IGNORE);
        try {
            String text = json.readValue(turn.text(), Reflection.class).reflection();
            return new Reflection(text == null ? "" : text.strip());
        } catch (JacksonException ex) {
            throw new AiUnavailableException("the reflection wasn't valid JSON", ex);
        }
    }

    /** What the model is told: the last 30 days in numbers, and titles of poems it may see. */
    static Map<String, Object> month(InsightsCalculator calc, Insights all) {
        Instant since = calc.now().minus(MONTH);
        List<PoemFact> poems = calc.library().poems();
        List<PoemFact> written = poems.stream().filter(p -> !p.writtenAt().isBefore(since)).toList();
        List<PoemFact> edited = poems.stream()
                .filter(p -> p.writtenAt().isBefore(since) && p.updatedAt() != null && !p.updatedAt().isBefore(since))
                .toList();
        List<String> hidden = poems.stream().filter(PoemFact::aiExcluded).map(InsightsCalculator::title).toList();

        Map<String, Integer> languages = new TreeMap<>();
        Map<String, Integer> tags = new TreeMap<>();
        Map<String, Integer> statuses = new TreeMap<>();
        for (PoemFact p : written) {
            languages.merge(InsightsCalculator.languageName(p.language()), 1, Integer::sum);
            statuses.merge(p.status().name().toLowerCase(), 1, Integer::sum);
            if (!p.aiExcluded()) {
                p.tags().forEach(t -> tags.merge(t, 1, Integer::sum));
            }
        }
        List<Insights.Day> days = all.activity().days();
        long activeDays = days.subList(Math.max(0, days.size() - 30), days.size()).stream().filter(d -> d.count() > 0).count();

        Map<String, Object> sent = new LinkedHashMap<>();
        sent.put("poemsWritten", written.size());
        sent.put("wordsWritten", written.stream().mapToLong(PoemFact::words).sum());
        sent.put("titlesWritten", written.stream().filter(p -> !p.aiExcluded()).map(InsightsCalculator::title).toList());
        sent.put("olderPoemsEdited", edited.size());
        sent.put("titlesEdited", edited.stream().filter(p -> !p.aiExcluded()).map(InsightsCalculator::title).limit(10).toList());
        sent.put("daysWithWriting", activeDays);
        sent.put("currentStreakDays", all.activity().currentStreak());
        sent.put("languages", languages);
        sent.put("tags", tags);
        sent.put("statusOfNewPoems", statuses);
        sent.put("allTimePoems", all.totals().poems());
        sent.put("postsPostedThisMonth", calc.posted().stream().filter(p -> !p.getPostedAt().isBefore(since)).count());
        sent.put("noticed", all.noticed().stream().map(Insights.Observation::text)
                .filter(text -> hidden.stream().noneMatch(text::contains)).toList());
        return sent;
    }

    private static String resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(path + " is missing", ex);
        }
    }
}
