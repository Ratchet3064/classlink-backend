package me.asell.classlink.student.dto;

import jakarta.validation.constraints.NotNull;

public record EnrollRequest(@NotNull Long courseId) {
}
