package me.asell.classlink.support;

import me.asell.classlink.ai.AiDraftType;
import me.asell.classlink.ai.AiUnavailableException;
import me.asell.classlink.ai.AiWriter;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Stands in for Claude in every integration test: no network, no key, no cost. It returns a fixed
 * text, remembers what it was given (so tests can check that only the minimum data is sent) and can
 * be switched off to test what happens when the AI is down.
 */
public class FakeAiWriter implements AiWriter {

    private volatile boolean available = true;
    private volatile AiDraftType lastType;
    private volatile String lastInstructions;
    private volatile String lastInput;

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public String write(AiDraftType type, String instructions, String input) {
        if (!available) {
            throw new AiUnavailableException("The AI is not available right now. Please try again later.");
        }
        lastType = type;
        lastInstructions = instructions;
        lastInput = input;
        return "AI text: " + type;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public AiDraftType lastType() {
        return lastType;
    }

    public String lastInstructions() {
        return lastInstructions;
    }

    public String lastInput() {
        return lastInput;
    }

    /** Used instead of the real writer (AiConfig) because it is @Primary. */
    @TestConfiguration
    public static class Config {

        @Bean
        @Primary
        FakeAiWriter fakeAiWriter() {
            return new FakeAiWriter();
        }
    }
}
