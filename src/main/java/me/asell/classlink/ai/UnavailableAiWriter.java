package me.asell.classlink.ai;

/** Used when ANTHROPIC_API_KEY is empty: the AI buttons are disabled and everything else works. */
public class UnavailableAiWriter implements AiWriter {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public String write(AiDraftType type, String instructions, String input) {
        throw new AiUnavailableException("AI is not set up for this institute.");
    }
}
