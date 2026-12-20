package me.asell.classlink.common;

/** Becomes HTTP 400: the request breaks a business rule. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
