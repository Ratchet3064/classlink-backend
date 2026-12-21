package me.asell.classlink.student.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The student's own details, used when registering and when editing. */
public record StudentDetailsInput(
        @NotBlank @Size(max = 120) String fullName,
        @NotNull @Min(1) @Max(13) Integer grade,
        @Min(2000) @Max(2100) Integer examYear,
        @Size(max = 120) String school,
        @Size(max = 30) String phone) {
}
