package me.asell.classlink.ai;

/** Becomes HTTP 503: the AI couldn't write a text. Nothing was saved, and the rest of the app works on. */
public class AiUnavailableException extends RuntimeException {

    public AiUnavailableException(String message) {
        super(message);
    }
}
