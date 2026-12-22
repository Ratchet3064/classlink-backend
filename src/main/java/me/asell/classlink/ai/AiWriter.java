package me.asell.classlink.ai;

/**
 * Writes a text from instructions and facts. The rest of the app only knows this interface, so it
 * doesn't matter whether Claude, the sample texts or (in tests) a fake writes the text.
 * See AiConfig for which one is used.
 */
public interface AiWriter {

    /** False when no API key is set: the AI buttons are then disabled. */
    boolean available();

    /** True for the sample writer (no real AI), so the pages can say so. */
    default boolean sample() {
        return false;
    }

    /**
     * Returns the text. Throws AiUnavailableException when no text could be written (no key, the API
     * failed or the request was declined), which the app turns into "try again later".
     *
     * @param type         what is being written (chooses the length limit, and is logged)
     * @param instructions what to write: one of the texts in Prompts
     * @param input        the facts, as JSON: exactly what is also stored with the draft
     */
    String write(AiDraftType type, String instructions, String input);
}
