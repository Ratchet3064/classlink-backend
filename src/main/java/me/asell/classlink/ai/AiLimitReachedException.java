package me.asell.classlink.ai;

/** The institute has used its AI drafts for today (app.ai.daily-limit). Answered with 429. */
public class AiLimitReachedException extends RuntimeException {

    public AiLimitReachedException() {
        super("Today's AI limit for this institute is reached. Try again tomorrow.");
    }
}
