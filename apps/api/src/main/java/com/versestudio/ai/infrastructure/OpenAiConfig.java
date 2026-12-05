package com.versestudio.ai.infrastructure;

import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.versestudio.ai.application.AiProperties;
import com.versestudio.ai.application.AiProvider;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Creates the OpenAI provider when {@code VERSE_OPENAI_API_KEY} is set. Without a key there
 * is no provider and the companion reports itself switched off; the rest of the app is unaffected.
 */
@Configuration(proxyBeanMethods = false)
public class OpenAiConfig {

    @Bean
    @ConditionalOnExpression("'${verse.ai.openai.api-key:}' != ''")
    OpenAiProvider openAiProvider(AiProperties properties) {
        AiProperties.OpenAi openai = properties.openai();
        LoggerFactory.getLogger(OpenAiConfig.class).info("Companion enabled: OpenAI, everyday model {}, deep model {}",
                properties.models().everyday().model(), properties.models().deep().model());
        return new OpenAiProvider(OpenAIOkHttpClient.builder()
                .apiKey(openai.apiKey())
                .baseUrl(openai.baseUrl())
                .timeout(openai.timeout())
                .maxRetries(openai.maxRetries())
                .build());
    }
}
