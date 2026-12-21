package me.asell.classlink.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import me.asell.classlink.attendance.AttendanceStatus;

/** One student's attendance in one class, newest first. studentName is only set for parents. */
public record CourseAttendance(
        Long studentId,
        String studentName,
        Long courseId,
        String courseName,
        int present,
        int total,
        List<Entry> sessions) {

    public record Entry(
            Long sessionId,
            LocalDate date,
            @JsonFormat(pattern = "HH:mm") LocalTime startTime,
            AttendanceStatus status) {
    }
}
