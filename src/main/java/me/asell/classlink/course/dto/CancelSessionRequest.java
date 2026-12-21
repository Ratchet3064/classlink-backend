package me.asell.classlink.course.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelSessionRequest(@NotBlank(message = "give a reason") @Size(max = 255) String reason) {
}
