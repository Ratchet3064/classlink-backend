package me.asell.classlink.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What the QR scanner typed: a student code such as RC-00042. */
public record ScanRequest(@NotBlank @Size(max = 100) String code) {
}
