package me.asell.classlink.demo;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import me.asell.classlink.course.dto.ScheduleSlot;
import me.asell.classlink.demo.DemoPlan.ClassPlan;

/** The two demo institutes. Every day of the week has a Vertex class, so the door screen always has a session. */
final class DemoPlans {

    private static final List<String> COMBINED_MATHS = List.of("Differentiation", "Integration", "Vectors",
            "Trigonometry", "Statics", "Probability", "Complex numbers", "Coordinate geometry");
    private static final List<String> PHYSICS = List.of("Mechanics", "Waves", "Thermal physics", "Electricity",
            "Magnetism", "Properties of matter", "Optics", "Electronics");
    private static final List<String> CHEMISTRY = List.of("Atomic structure", "Chemical bonding", "Organic chemistry",
            "Equilibrium", "Rates of reaction", "Electrochemistry", "Thermochemistry", "Industrial chemistry");
    private static final List<String> MATHS = List.of("Algebra", "Geometry", "Fractions", "Indices", "Sets",
            "Statistics", "Graphs", "Areas and volumes");
    private static final List<String> SCIENCE = List.of("Living cells", "Motion", "Chemical reactions", "Electricity",
            "Light", "Ecosystems", "Acids and bases", "Heat");

    private DemoPlans() {
    }

    static List<DemoPlan> all() {
        return List.of(vertex(), prism());
    }

    static DemoPlan vertex() {
        BigDecimal al = new BigDecimal("3500.00");
        BigDecimal ol = new BigDecimal("2500.00");
        List<ClassPlan> classes = List.of(
                new ClassPlan("Combined Maths - Grade 12", "Combined Mathematics", 12, 0, 0, al,
                        List.of(slot(DayOfWeek.WEDNESDAY, 15, 30, 17, 30), slot(DayOfWeek.SATURDAY, 8, 0, 11, 0)),
                        COMBINED_MATHS),
                new ClassPlan("Combined Maths - Grade 13", "Combined Mathematics", 13, 0, 0, al,
                        List.of(slot(DayOfWeek.THURSDAY, 15, 30, 17, 30), slot(DayOfWeek.SUNDAY, 8, 0, 11, 0)),
                        COMBINED_MATHS),
                new ClassPlan("Physics - Grade 12", "Physics", 12, 1, 1, al,
                        List.of(slot(DayOfWeek.SATURDAY, 13, 0, 16, 0)), PHYSICS),
                new ClassPlan("Chemistry - Grade 13", "Chemistry", 13, 2, 1, al,
                        List.of(slot(DayOfWeek.SUNDAY, 13, 0, 16, 0)), CHEMISTRY),
                new ClassPlan("Maths - Grade 10", "Mathematics", 10, 3, 2, ol,
                        List.of(slot(DayOfWeek.TUESDAY, 15, 30, 17, 30), slot(DayOfWeek.SATURDAY, 16, 30, 18, 30)),
                        MATHS),
                new ClassPlan("Science - Grade 11", "Science", 11, 3, 2, ol,
                        List.of(slot(DayOfWeek.MONDAY, 15, 30, 17, 30), slot(DayOfWeek.FRIDAY, 15, 30, 17, 30)),
                        SCIENCE));
        // Student 1 (VA-00001) is in Grade 12; student 2 (Grade 10) is their sibling (same parent login).
        List<Integer> grades = new ArrayList<>(List.of(12, 10));
        int[] cycle = {12, 13, 10, 11};
        for (int i = 0; grades.size() < 92; i++) {
            grades.add(cycle[i % cycle.length]);
        }
        return new DemoPlan(DemoDataService.VERTEX_SLUG, "Vertex Academy", "VA", "Chaminda Wijesekara", true,
                List.of("Nuwan Perera", "Sanduni Fernando", "Ruwan Jayawardena", "Malini Rajapakse"),
                List.of("Hall A", "Hall B", "Hall C"), classes, grades, 26, 20261);
    }

    static DemoPlan prism() {
        List<ClassPlan> classes = List.of(
                new ClassPlan("Maths - Grade 11", "Mathematics", 11, 0, 0, new BigDecimal("2000.00"),
                        List.of(slot(DayOfWeek.WEDNESDAY, 16, 0, 18, 0), slot(DayOfWeek.SATURDAY, 9, 0, 11, 0)),
                        MATHS));
        return new DemoPlan(DemoDataService.PRISM_SLUG, "Prism Tuition", "PT", "Anoma Gunasekara", false,
                List.of("Dinesh Kumar"), List.of("Main hall"), classes,
                List.of(11, 11, 11, 11, 11, 11, 11, 11, 11, 11), 4, 20262);
    }

    private static ScheduleSlot slot(DayOfWeek day, int startHour, int startMinute, int endHour, int endMinute) {
        return new ScheduleSlot(day, LocalTime.of(startHour, startMinute), LocalTime.of(endHour, endMinute));
    }
}
