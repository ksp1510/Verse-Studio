package com.versestudio.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.GeminiProperties;
import com.versestudio.common.error.DomainException;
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
    void aFreeTierOrBadKeyIsARefusalAndOtherErrorsAreNot() {
        assertThatThrownBy(() -> GeminiImageProvider.refusal(429,
                "{\"error\":{\"code\":429,\"message\":\"Quota exceeded for metric generate_content_free_tier_requests, limit: 0\",\"status\":\"RESOURCE_EXHAUSTED\"}}"))
                .isInstanceOf(DomainException.class).hasMessageContaining("billing");
        assertThatThrownBy(() -> GeminiImageProvider.refusal(400,
                "{\"error\":{\"message\":\"API key not valid. Please pass a valid API key.\",\"status\":\"INVALID_ARGUMENT\"}}"))
                .isInstanceOf(DomainException.class).hasMessageContaining("VERSE_GEMINI_API_KEY");
        GeminiImageProvider.refusal(429, "{\"error\":{\"message\":\"Resource has been exhausted (e.g. check quota).\"}}");
        GeminiImageProvider.refusal(500, "internal");
    }

    @Test
    void anAnswerWithoutAnImageIsAFailure() {
        assertThatThrownBy(() -> provider.image("{\"steps\":[{\"type\":\"model_output\",\"content\":[]}]}"))
                .isInstanceOf(AiUnavailableException.class);
    }
}
