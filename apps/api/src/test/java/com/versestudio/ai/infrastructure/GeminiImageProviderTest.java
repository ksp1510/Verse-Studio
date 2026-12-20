package com.versestudio.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.GeminiProperties;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Finds the image in either of Gemini's answer shapes. */
class GeminiImageProviderTest {

    private static final String DATA = Base64.getEncoder().encodeToString(new byte[] {1, 2, 3});
    private final GeminiImageProvider provider = new GeminiImageProvider(
            new GeminiProperties("key", "m", "https://example.invalid", "r", "1K", Duration.ofSeconds(1),
                    BigDecimal.ONE),
            JsonMapper.builder().build());

    @Test
    void readsAnInteractionsImageBlock() {
        var image = provider.image("""
                {"steps":[{"type":"thought"},{"type":"model_output","content":[
                  {"type":"text","text":"here"},{"type":"image","data":"%s","mime_type":"image/png"}]}]}
                """.formatted(DATA));
        assertThat(image.bytes()).containsExactly(1, 2, 3);
        assertThat(image.mimeType()).isEqualTo("image/png");
    }

    @Test
    void readsAGenerateContentInlinePart() {
        var image = provider.image("""
                {"candidates":[{"content":{"parts":[{"text":"x"},{"inlineData":{"mimeType":"image/jpeg","data":"%s"}}]}}]}
                """.formatted(DATA));
        assertThat(image.bytes()).containsExactly(1, 2, 3);
        assertThat(image.mimeType()).isEqualTo("image/jpeg");
    }

    @Test
    void anAnswerWithoutAnImageIsAFailure() {
        assertThatThrownBy(() -> provider.image("{\"steps\":[{\"type\":\"model_output\",\"content\":[]}]}"))
                .isInstanceOf(AiUnavailableException.class);
    }
}
