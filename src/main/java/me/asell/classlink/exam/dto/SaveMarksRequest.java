package me.asell.classlink.exam.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/** The whole grid. A row without a score means the student was absent: an existing mark is removed. */
public record SaveMarksRequest(@NotNull @Valid List<MarkInput> marks) {

    public record MarkInput(
            @NotNull Long studentId,
            BigDecimal score,
            @Size(max = 1000, message = "At most 1000 characters") String feedback) {
    }
}
