package me.asell.classlink.common;

/** Someone asked too often (e.g. too many institute sign-ups from one network). Answered with 429. */
public class TooManyRequestsException extends RuntimeException {

    public TooManyRequestsException(String message) {
        super(message);
    }
}
