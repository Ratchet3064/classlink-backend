package me.asell.classlink.attendance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.asell.classlink.attendance.dto.CourseAttendance;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.user.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Attendance history per class: for the student's page, and for students and parents themselves. */
@Service
public class AttendanceQueryService {

    private final AttendanceRepository attendanceRepository;
    private final StudentRepository studentRepository;

    public AttendanceQueryService(AttendanceRepository attendanceRepository, StudentRepository studentRepository) {
        this.attendanceRepository = attendanceRepository;
        this.studentRepository = studentRepository;
    }

    @Transactional(readOnly = true)
    public List<CourseAttendance> forStudent(Long studentId) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new NotFoundException("Student not found"));
        return history(List.of(student), false);
    }

    /** A student's own attendance, or a parent's children's. Decided from the user's id only. */
    @Transactional(readOnly = true)
    public List<CourseAttendance> forUser(CurrentUser user) {
        boolean parent = user.role() == Role.PARENT;
        List<Student> students = parent
                ? studentRepository.findByParentIdOrderByFullNameAsc(user.id())
                : studentRepository.findByUserId(user.id()).stream().toList();
        return history(students, parent);
    }

    private List<CourseAttendance> history(List<Student> students, boolean showStudentName) {
        // The query is sorted by student and class, so each group stays together and in order.
        Map<String, List<Attendance>> groups = new LinkedHashMap<>();
        for (Attendance a : attendanceRepository.findHistory(students.stream().map(Student::getId).toList())) {
            String key = a.getStudent().getId() + "-" + a.getSession().getCourse().getId();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(a);
        }
        return groups.values().stream().map(group -> toResponse(group, showStudentName)).toList();
    }

    private static CourseAttendance toResponse(List<Attendance> group, boolean showStudentName) {
        Attendance first = group.get(0);
        int present = (int) group.stream().filter(a -> a.getStatus() == AttendanceStatus.PRESENT).count();
        return new CourseAttendance(first.getStudent().getId(),
                showStudentName ? first.getStudent().getFullName() : null,
                first.getSession().getCourse().getId(), first.getSession().getCourse().getName(),
                present, group.size(),
                group.stream().map(a -> new CourseAttendance.Entry(a.getSession().getId(), a.getSession().getDate(),
                        a.getSession().getStartTime(), a.getStatus())).toList());
    }
}
