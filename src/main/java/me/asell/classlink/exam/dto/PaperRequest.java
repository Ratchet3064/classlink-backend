package me.asell.classlink.exam.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record PaperRequest(
        @NotBlank(message = "Enter a title") @Size(max = 150, message = "At most 150 characters") String title,
        @NotNull(message = "Choose the date") LocalDate heldOn,
        @NotNull(message = "Enter the highest possible mark") @Min(value = 1, message = "At least 1")
        @Max(value = 1000, message = "At most 1000") Integer maxMarks) {
}
