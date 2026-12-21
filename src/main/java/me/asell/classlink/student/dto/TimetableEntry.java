package me.asell.classlink.student.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.DayOfWeek;
import java.time.LocalTime;

/** One weekly slot on a personal timetable. {@code studentName} is set only for parents. */
public record TimetableEntry(
        DayOfWeek dayOfWeek,
        @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        @JsonFormat(pattern = "HH:mm") LocalTime endTime,
        Long courseId,
        String courseName,
        String subject,
        String hallName,
        String teacherName,
        String studentName) {
}
