package me.asell.classlink.student.dto;

import java.time.LocalDate;
import me.asell.classlink.student.Enrollment;

/** A student in a class's student list. */
public record CourseStudentResponse(Long studentId, String studentCode, String fullName, int grade,
                                    LocalDate enrolledOn) {

    public static CourseStudentResponse of(Enrollment e) {
        return new CourseStudentResponse(e.getStudent().getId(), e.getStudent().getStudentCode(),
                e.getStudent().getFullName(), e.getStudent().getGrade(), e.getEnrolledOn());
    }
}
