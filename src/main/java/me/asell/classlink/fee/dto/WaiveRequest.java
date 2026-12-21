package me.asell.classlink.fee.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WaiveRequest(@NotBlank(message = "give a reason") @Size(max = 255) String reason) {
}
