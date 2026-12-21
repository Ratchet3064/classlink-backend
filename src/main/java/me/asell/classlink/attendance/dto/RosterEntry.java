package me.asell.classlink.attendance.dto;

import java.time.LocalDateTime;
import me.asell.classlink.attendance.Attendance;
import me.asell.classlink.attendance.AttendanceMethod;
import me.asell.classlink.attendance.AttendanceStatus;
import me.asell.classlink.student.Student;

/** One student on a session's list. status, method and markedAt are null when not marked yet. */
public record RosterEntry(
        Long studentId,
        String studentCode,
        String studentName,
        AttendanceStatus status,
        AttendanceMethod method,
        LocalDateTime markedAt) {

    public static RosterEntry marked(Attendance a) {
        return new RosterEntry(a.getStudent().getId(), a.getStudent().getStudentCode(),
                a.getStudent().getFullName(), a.getStatus(), a.getMethod(), a.getMarkedAt());
    }

    public static RosterEntry notMarked(Student s) {
        return new RosterEntry(s.getId(), s.getStudentCode(), s.getFullName(), null, null, null);
    }
}
