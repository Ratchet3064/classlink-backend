package me.asell.classlink.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What the teacher wants in a new paper. {@code notes} is optional (e.g. "two essay questions"). */
public record PaperDraftRequest(
        @NotBlank(message = "Enter a topic") @Size(max = 150, message = "At most 150 characters") String topic,
        @Min(value = 1, message = "At least 1 question") @Max(value = 30, message = "At most 30 questions")
        int questions,
        @Min(value = 1, message = "At least 1 mark") @Max(value = 1000, message = "At most 1000 marks")
        int maxMarks,
        @Size(max = 500, message = "At most 500 characters") String notes) {
}
