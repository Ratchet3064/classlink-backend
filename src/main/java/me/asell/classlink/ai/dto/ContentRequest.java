package me.asell.classlink.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The teacher's (edited) text of a draft. */
public record ContentRequest(
        @NotBlank(message = "The text can't be empty") @Size(max = 10000, message = "At most 10000 characters")
        String content) {
}
