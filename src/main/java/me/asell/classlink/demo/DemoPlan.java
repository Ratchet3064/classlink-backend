package me.asell.classlink.demo;

import java.math.BigDecimal;
import java.util.List;
import me.asell.classlink.course.dto.ScheduleSlot;

/**
 * What one demo institute contains. Plain data: DemoPlans holds the two plans, DemoBuilder turns a
 * plan into rows. Teachers and halls are referred to by their position in the lists.
 *
 * @param withOffice     true = an office staff member (office@...); false = the owner takes the fees
 * @param teachers       full names; the first one logs in as teacher@...
 * @param studentGrades  one grade per student, in registration order (so student 1 gets code XX-00001)
 * @param weeks          how many weeks of history (attendance, fees, papers) before today
 */
public record DemoPlan(String slug, String name, String codePrefix, String ownerName, boolean withOffice,
                       List<String> teachers, List<String> halls, List<ClassPlan> classes,
                       List<Integer> studentGrades, int weeks, long seed) {

    /** A class ("course" in code). Students of its grade join it. */
    public record ClassPlan(String name, String subject, int grade, int teacher, int hall, BigDecimal monthlyFee,
                            List<ScheduleSlot> timetable, List<String> topics) {
    }
}
