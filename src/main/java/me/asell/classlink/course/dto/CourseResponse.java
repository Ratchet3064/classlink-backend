package me.asell.classlink.course.dto;

import java.math.BigDecimal;
import java.util.List;
import me.asell.classlink.course.Course;
import me.asell.classlink.user.dto.UserSummary;

public record CourseResponse(
        Long id,
        String name,
        String subject,
        int grade,
        UserSummary teacher,
        HallResponse hall,
        BigDecimal monthlyFee,
        boolean active,
        List<ScheduleSlot> schedule) {

    public static CourseResponse of(Course course) {
        return new CourseResponse(course.getId(), course.getName(), course.getSubject(), course.getGrade(),
                UserSummary.of(course.getTeacher()), HallResponse.of(course.getHall()),
                course.getMonthlyFee(), course.isActive(),
                course.getSchedules().stream().map(ScheduleSlot::of).toList());
    }
}
