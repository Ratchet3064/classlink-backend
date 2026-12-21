package me.asell.classlink.course.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/** Create or edit a class. {@code schedule} is the complete weekly timetable. */
public record CourseRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 80) String subject,
        @NotNull @Min(1) @Max(13) Integer grade,
        @NotNull Long teacherId,
        Long hallId,
        @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal monthlyFee,
        @NotEmpty(message = "add at least one timetable slot") @Size(max = 14) List<@Valid ScheduleSlot> schedule) {
}
