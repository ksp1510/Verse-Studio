package com.versestudio.ai.infrastructure;

import com.versestudio.ai.application.GeminiProperties;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Creates the Gemini image provider when {@code VERSE_GEMINI_API_KEY} is set. */
@Configuration(proxyBeanMethods = false)
public class GeminiConfig {

    @Bean
    @ConditionalOnExpression("'${verse.ai.gemini.api-key:}' != ''")
    GeminiImageProvider geminiImageProvider(GeminiProperties properties, JsonMapper json) {
        LoggerFactory.getLogger(GeminiConfig.class).info("Design backgrounds enabled: Gemini, model {}",
                properties.model());
        return new GeminiImageProvider(properties, json);
    }
}
