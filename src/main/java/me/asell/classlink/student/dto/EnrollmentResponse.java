package me.asell.classlink.student.dto;

import java.time.LocalDate;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentStatus;

public record EnrollmentResponse(
        Long id,
        Long courseId,
        String courseName,
        String subject,
        EnrollmentStatus status,
        LocalDate enrolledOn,
        LocalDate leftOn) {

    public static EnrollmentResponse of(Enrollment e) {
        return new EnrollmentResponse(e.getId(), e.getCourse().getId(), e.getCourse().getName(),
                e.getCourse().getSubject(), e.getStatus(), e.getEnrolledOn(), e.getLeftOn());
    }
}
