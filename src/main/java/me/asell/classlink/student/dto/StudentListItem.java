package me.asell.classlink.student.dto;

import me.asell.classlink.student.Student;

public record StudentListItem(
        Long id,
        String studentCode,
        String fullName,
        int grade,
        Integer examYear,
        String school,
        String phone,
        String parentName,
        boolean active) {

    public static StudentListItem of(Student s) {
        return new StudentListItem(s.getId(), s.getStudentCode(), s.getFullName(), s.getGrade(),
                s.getExamYear(), s.getSchool(), s.getPhone(),
                s.getParent() == null ? null : s.getParent().getFullName(), s.isActive());
    }
}
