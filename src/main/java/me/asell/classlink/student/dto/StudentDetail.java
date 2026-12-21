package me.asell.classlink.student.dto;

import java.util.List;
import me.asell.classlink.student.Student;
import me.asell.classlink.user.dto.UserResponse;

/** Everything on the student's page: details, parent, own login and classes. */
public record StudentDetail(
        Long id,
        String studentCode,
        String fullName,
        int grade,
        Integer examYear,
        String school,
        String phone,
        boolean active,
        UserResponse parent,
        UserResponse login,
        List<EnrollmentResponse> enrollments) {

    public static StudentDetail of(Student s, List<EnrollmentResponse> enrollments) {
        return new StudentDetail(s.getId(), s.getStudentCode(), s.getFullName(), s.getGrade(),
                s.getExamYear(), s.getSchool(), s.getPhone(), s.isActive(),
                s.getParent() == null ? null : UserResponse.of(s.getParent()),
                s.getUser() == null ? null : UserResponse.of(s.getUser()),
                enrollments);
    }
}
