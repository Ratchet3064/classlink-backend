package me.asell.classlink.ai.dto;

/** Can the AI buttons be used? {@code sample}: texts are fixed samples, not real AI (APP_AI_FAKE). */
public record AiStatus(boolean available, boolean sample) {
}
