package me.asell.classlink.common;

/** Becomes HTTP 404. Also used when a record exists but belongs to another institute. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
