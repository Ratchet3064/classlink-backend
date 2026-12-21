package me.asell.classlink.tenant.dto;

/** Answer to "can I use this subdomain?". message explains why not. */
public record SlugCheckResponse(boolean available, String message) {
}
