package me.asell.classlink.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Chooses who writes the AI texts, from the settings in application.yml / .env. */
@Configuration
public class AiConfig {

    @Bean
    AiWriter aiWriter(@Value("${app.ai.api-key:}") String apiKey,
                      @Value("${app.ai.model}") String model,
                      @Value("${app.ai.fake:false}") boolean fake) {
        if (fake) {
            return new SampleAiWriter();
        }
        if (apiKey.isBlank()) {
            return new UnavailableAiWriter();
        }
        return new ClaudeAiWriter(apiKey, model);
    }
}
