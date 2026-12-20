package com.versestudio.ai.application;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Image generation with Google Gemini under {@code verse.ai.gemini}, used for design
 * backgrounds. No key means no generated backgrounds; everything else works.
 *
 * @param apiKey           secret; from {@code VERSE_GEMINI_API_KEY}, never committed
 * @param model            the image model: {@code gemini-nano-banana-3} (Google's choice for new work), or
 *                         {@code gemini-3.1-flash-lite-image} (fastest), both US$0.0336 at 1K
 * @param baseUrl          the API address; changed only by tests
 * @param apiRevision      the {@code Api-Revision} header the Interactions API expects
 * @param imageSize        1K, 2K or 4K (larger costs more on some models)
 * @param timeout          how long one image may take
 * @param pricePerImageUsd what one image costs, counted against the monthly budget
 */
@ConfigurationProperties("verse.ai.gemini")
public record GeminiProperties(
        String apiKey,
        @DefaultValue("gemini-nano-banana-3") String model,
        @DefaultValue("https://generativelanguage.googleapis.com/v1beta") String baseUrl,
        @DefaultValue("2026-05-20") String apiRevision,
        @DefaultValue("1K") String imageSize,
        @DefaultValue("60s") Duration timeout,
        @DefaultValue("0.0336") BigDecimal pricePerImageUsd) {

    public boolean configured() {
        return apiKey != null && !apiKey.isBlank();
    }
}
