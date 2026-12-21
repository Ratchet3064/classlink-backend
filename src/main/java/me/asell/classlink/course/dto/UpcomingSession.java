package me.asell.classlink.course.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.LocalTime;
import me.asell.classlink.course.CourseSession;
import me.asell.classlink.course.SessionStatus;

/** A coming session as teachers, students and parents see it. studentName is only set for parents. */
public record UpcomingSession(
        Long id,
        String courseName,
        String hallName,
        LocalDate date,
        @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        @JsonFormat(pattern = "HH:mm") LocalTime endTime,
        SessionStatus status,
        boolean moved,
        LocalDate scheduledDate,
        @JsonFormat(pattern = "HH:mm") LocalTime scheduledStart,
        String note,
        String studentName) {

    public static UpcomingSession of(CourseSession s, String studentName) {
        return new UpcomingSession(s.getId(), s.getCourse().getName(),
                s.getHall() == null ? null : s.getHall().getName(),
                s.getDate(), s.getStartTime(), s.getEndTime(), s.getStatus(), s.isMoved(),
                s.getScheduledDate(), s.getScheduledStart(), s.getNote(), studentName);
    }
}
