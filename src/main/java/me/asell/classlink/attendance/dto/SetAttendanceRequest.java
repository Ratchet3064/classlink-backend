package me.asell.classlink.attendance.dto;

import jakarta.validation.constraints.NotNull;
import me.asell.classlink.attendance.AttendanceStatus;

public record SetAttendanceRequest(@NotNull AttendanceStatus status) {
}
