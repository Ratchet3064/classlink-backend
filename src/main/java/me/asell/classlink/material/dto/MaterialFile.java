package me.asell.classlink.material.dto;

import org.springframework.core.io.Resource;

/** A file to download: what the browser is told, and the bytes. */
public record MaterialFile(String fileName, String contentType, long sizeBytes, Resource content) {
}
