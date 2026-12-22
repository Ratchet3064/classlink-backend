package me.asell.classlink.ai.dto;

/**
 * Can the AI buttons be used? {@code sample}: texts are fixed samples, not real AI (APP_AI_FAKE).
 * {@code usedToday} of {@code dailyLimit} AI drafts are used; at the limit the buttons are off until tomorrow.
 */
public record AiStatus(boolean available, boolean sample, int usedToday, int dailyLimit) {
}
