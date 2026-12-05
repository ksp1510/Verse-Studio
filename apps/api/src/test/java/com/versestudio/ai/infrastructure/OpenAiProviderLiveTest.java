package com.versestudio.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiRequest;
import com.versestudio.ai.application.AiStreamListener;
import com.versestudio.ai.application.AiTool;
import com.versestudio.ai.application.AiTurn;
import com.versestudio.ai.application.ModelSpec;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * One real turn with a tool call against OpenAI (ADR 0005, Testing). Skipped unless run with
 * {@code -Dverse.ai.live=true} and {@code VERSE_OPENAI_API_KEY} set; costs a fraction of a cent.
 * Model: {@code -Dverse.ai.live.model=...} (default gpt-6.1-terra), effort {@code -Dverse.ai.live.effort=low}.
 */
@EnabledIfSystemProperty(named = "verse.ai.live", matches = "true")
class OpenAiProviderLiveTest {

    private static final AiTool COUNT_POEMS = new AiTool("count_poems", "How many poems the writer has with a tag.",
            Map.of("type", "object",
                    "properties", Map.of("tag", Map.of("type", "string", "description", "The tag")),
                    "required", List.of("tag"),
                    "additionalProperties", false));

    @Test
    void streamsAReplyAfterAToolCall() {
        var provider = new OpenAiProvider(OpenAIOkHttpClient.builder()
                .apiKey(System.getenv("VERSE_OPENAI_API_KEY"))
                .timeout(Duration.ofSeconds(90))
                .build());
        var model = new ModelSpec(System.getProperty("verse.ai.live.model", "gpt-6.1-terra"),
                System.getProperty("verse.ai.live.effort", "low"));
        List<AiItem> input = new ArrayList<>(List.of(
                new AiItem.UserMessage("How many of my poems are tagged 'rain'? Use the tool, then answer in one sentence.")));
        String instructions = "You help a poet with their library. Always use tools to look things up.";

        AiTurn first = provider.respond(model, new AiRequest(instructions, input, List.of(COUNT_POEMS), 2000),
                AiStreamListener.IGNORE);
        assertThat(first.toolCalls()).as("tool call").hasSize(1);
        assertThat(first.toolCalls().getFirst().name()).isEqualTo("count_poems");
        assertThat(first.toolCalls().getFirst().arguments()).contains("rain");

        input.addAll(first.output());
        input.add(new AiItem.ToolResult(first.toolCalls().getFirst().callId(), "{\"count\": 7}"));
        StringBuilder streamed = new StringBuilder();
        AiTurn second = provider.respond(model, new AiRequest(instructions, input, List.of(COUNT_POEMS), 2000),
                streamed::append);

        System.out.printf("model %s: first %s, second %s, reply: %s%n", model.name(), first.usage(), second.usage(),
                second.text());
        assertThat(second.toolCalls()).isEmpty();
        assertThat(second.text()).containsAnyOf("7", "seven", "Seven").isEqualTo(streamed.toString());
        assertThat(second.usage().inputTokens()).isPositive();
        assertThat(second.usage().outputTokens()).isPositive();
    }
}
