package com.versestudio.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.versestudio.ai.application.GeminiProperties;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Duration;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.json.JsonMapper;

/**
 * One real picture from Gemini at 4:5. Skipped unless run with {@code -Dverse.ai.live=true}
 * and {@code VERSE_GEMINI_API_KEY} set (a paid plan: the free tier makes no images); costs
 * about US$0.03. Model: {@code -Dverse.ai.live.image-model=...} (default gemini-nano-banana-3).
 */
@EnabledIfSystemProperty(named = "verse.ai.live", matches = "true")
class GeminiImageProviderLiveTest {

    @Test
    void paintsAPortraitPicture() throws Exception {
        var provider = new GeminiImageProvider(new GeminiProperties(System.getenv("VERSE_GEMINI_API_KEY"),
                System.getProperty("verse.ai.live.image-model", "gemini-nano-banana-3"),
                "https://generativelanguage.googleapis.com/v1beta", "2026-05-20", "1K", Duration.ofSeconds(90),
                new BigDecimal("0.0336")), JsonMapper.builder().build());

        var image = provider.generate("Watercolour of a tin roof under monsoon cloud, deep indigo, calm empty"
                + " middle. No text, letters or words.", "4:5");

        var decoded = ImageIO.read(new ByteArrayInputStream(image.bytes()));
        assertThat(decoded).as("a decodable picture (%s)", image.mimeType()).isNotNull();
        assertThat(decoded.getHeight()).isGreaterThan(decoded.getWidth());
    }
}
