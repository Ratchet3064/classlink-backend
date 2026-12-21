package me.asell.classlink.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code login} is an email address, or a student code (e.g. RC-00042) for students. */
public record LoginRequest(
        @NotBlank @Size(max = 160) String login,
        @NotBlank String password) {
}
