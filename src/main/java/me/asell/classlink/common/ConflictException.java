package me.asell.classlink.common;

/** Becomes HTTP 409: something with the same unique value already exists (slug, email, ...). */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
