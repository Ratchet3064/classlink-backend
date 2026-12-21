package me.asell.classlink.student;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.course.Course;
import me.asell.classlink.course.CourseRepository;
import me.asell.classlink.course.CourseSchedule;
import me.asell.classlink.student.dto.TimetableEntry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "My timetable": the weekly slots of the classes that concern the logged-in user.
 * Each role only ever sees its own classes, decided here from the user's id.
 */
@Service
public class TimetableService {

    private final CourseRepository courseRepository;
    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;

    public TimetableService(CourseRepository courseRepository, StudentRepository studentRepository,
                            EnrollmentRepository enrollmentRepository) {
        this.courseRepository = courseRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
    }

    @Transactional(readOnly = true)
    public List<TimetableEntry> forUser(CurrentUser user) {
        List<TimetableEntry> entries = new ArrayList<>();
        switch (user.role()) {
            case TEACHER -> courseRepository.findByTeacherIdAndActiveTrueOrderByNameAsc(user.id())
                    .forEach(course -> addSlots(entries, course, null));
            case STUDENT -> studentRepository.findByUserId(user.id())
                    .ifPresent(student -> addEnrolledSlots(entries, List.of(student), false));
            case PARENT -> addEnrolledSlots(entries,
                    studentRepository.findByParentIdOrderByFullNameAsc(user.id()), true);
            default -> {
                // OWNER and STAFF use the Classes page instead.
            }
        }
        entries.sort(Comparator.comparing(TimetableEntry::dayOfWeek)
                .thenComparing(TimetableEntry::startTime)
                .thenComparing(TimetableEntry::courseName));
        return entries;
    }

    private void addEnrolledSlots(List<TimetableEntry> entries, List<Student> students, boolean showStudentName) {
        List<Long> studentIds = students.stream().filter(Student::isActive).map(Student::getId).toList();
        if (studentIds.isEmpty()) {
            return;
        }
        for (Enrollment enrollment : enrollmentRepository.findByStudentIdInAndStatus(studentIds,
                EnrollmentStatus.ACTIVE)) {
            if (enrollment.getCourse().isActive()) {
                addSlots(entries, enrollment.getCourse(),
                        showStudentName ? enrollment.getStudent().getFullName() : null);
            }
        }
    }

    private static void addSlots(List<TimetableEntry> entries, Course course, String studentName) {
        for (CourseSchedule slot : course.getSchedules()) {
            entries.add(new TimetableEntry(slot.getDayOfWeek(), slot.getStartTime(), slot.getEndTime(),
                    course.getId(), course.getName(), course.getSubject(),
                    course.getHall() == null ? null : course.getHall().getName(),
                    course.getTeacher().getFullName(), studentName));
        }
    }
}
