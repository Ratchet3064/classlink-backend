package me.asell.classlink.student.dto;

import jakarta.validation.constraints.NotNull;

public record SetStudentActiveRequest(@NotNull Boolean active) {
}
