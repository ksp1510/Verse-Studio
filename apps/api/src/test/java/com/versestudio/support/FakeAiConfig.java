package com.versestudio.support;

import com.versestudio.ai.application.FakeAiProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Integration tests talk to a scripted provider, never OpenAI. */
@TestConfiguration(proxyBeanMethods = false)
public class FakeAiConfig {

    @Bean
    FakeAiProvider fakeAiProvider() {
        return new FakeAiProvider();
    }
}
