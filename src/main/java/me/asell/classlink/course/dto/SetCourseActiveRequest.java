package me.asell.classlink.course.dto;

import jakarta.validation.constraints.NotNull;

public record SetCourseActiveRequest(@NotNull Boolean active) {
}
