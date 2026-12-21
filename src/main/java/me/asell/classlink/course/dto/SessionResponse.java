package me.asell.classlink.course.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.LocalTime;
import me.asell.classlink.course.CourseSession;
import me.asell.classlink.course.SessionStatus;

/**
 * One session for the office and the teacher. present, marked and expected are numbers of students.
 * notMarked: the day is over, nobody was marked, and it was not cancelled.
 */
public record SessionResponse(
        Long id,
        Long courseId,
        String courseName,
        String teacherName,
        Long hallId,
        String hallName,
        LocalDate date,
        @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        @JsonFormat(pattern = "HH:mm") LocalTime endTime,
        SessionStatus status,
        boolean moved,
        LocalDate scheduledDate,
        @JsonFormat(pattern = "HH:mm") LocalTime scheduledStart,
        String note,
        int present,
        int marked,
        int expected,
        boolean notMarked) {

    public static SessionResponse of(CourseSession s, int present, int marked, int expected, LocalDate today) {
        return new SessionResponse(s.getId(), s.getCourse().getId(), s.getCourse().getName(),
                s.getCourse().getTeacher().getFullName(),
                s.getHall() == null ? null : s.getHall().getId(),
                s.getHall() == null ? null : s.getHall().getName(),
                s.getDate(), s.getStartTime(), s.getEndTime(), s.getStatus(), s.isMoved(),
                s.getScheduledDate(), s.getScheduledStart(), s.getNote(), present, marked, expected,
                s.getStatus() == SessionStatus.SCHEDULED && marked == 0 && s.getDate().isBefore(today));
    }
}
