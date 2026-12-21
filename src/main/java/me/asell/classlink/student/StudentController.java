package me.asell.classlink.student;

import jakarta.validation.Valid;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.PageResponse;
import me.asell.classlink.student.dto.CourseStudentResponse;
import me.asell.classlink.student.dto.EnrollRequest;
import me.asell.classlink.student.dto.EnrollmentResponse;
import me.asell.classlink.student.dto.ParentInput;
import me.asell.classlink.student.dto.RegisterStudentRequest;
import me.asell.classlink.student.dto.SetStudentActiveRequest;
import me.asell.classlink.student.dto.StudentDetail;
import me.asell.classlink.student.dto.StudentDetailsInput;
import me.asell.classlink.student.dto.StudentListItem;
import me.asell.classlink.student.dto.StudentLoginInput;
import me.asell.classlink.student.dto.TimetableEntry;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Students, their enrolments in classes, and personal timetables. */
@RestController
public class StudentController {

    private final StudentService studentService;
    private final EnrollmentService enrollmentService;
    private final TimetableService timetableService;

    public StudentController(StudentService studentService, EnrollmentService enrollmentService,
                             TimetableService timetableService) {
        this.studentService = studentService;
        this.enrollmentService = enrollmentService;
        this.timetableService = timetableService;
    }

    @GetMapping("/api/students")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public PageResponse<StudentListItem> search(@RequestParam(defaultValue = "") String q,
                                                @RequestParam(defaultValue = "0") int page) {
        return studentService.search(q, page);
    }

    @GetMapping("/api/students/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public StudentDetail get(@PathVariable Long id) {
        return studentService.get(id);
    }

    @PostMapping("/api/students")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    @ResponseStatus(HttpStatus.CREATED)
    public StudentDetail register(@Valid @RequestBody RegisterStudentRequest request) {
        return studentService.register(request);
    }

    @PutMapping("/api/students/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public StudentDetail update(@PathVariable Long id, @Valid @RequestBody StudentDetailsInput request) {
        return studentService.update(id, request);
    }

    @PutMapping("/api/students/{id}/parent")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public StudentDetail setParent(@PathVariable Long id, @Valid @RequestBody ParentInput request) {
        return studentService.setParent(id, request);
    }

    @PostMapping("/api/students/{id}/login")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    @ResponseStatus(HttpStatus.CREATED)
    public StudentDetail createLogin(@PathVariable Long id, @Valid @RequestBody StudentLoginInput request) {
        return studentService.createLogin(id, request);
    }

    @PutMapping("/api/students/{id}/active")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public StudentDetail setActive(@PathVariable Long id, @Valid @RequestBody SetStudentActiveRequest request) {
        return studentService.setActive(id, request.active());
    }

    @PostMapping("/api/students/{id}/enrollments")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    @ResponseStatus(HttpStatus.CREATED)
    public EnrollmentResponse enroll(@PathVariable Long id, @Valid @RequestBody EnrollRequest request) {
        return enrollmentService.enroll(id, request.courseId());
    }

    @PutMapping("/api/enrollments/{id}/leave")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public EnrollmentResponse leave(@PathVariable Long id) {
        return enrollmentService.leave(id);
    }

    /** The students in a class. Teachers may only ask for their own classes. */
    @GetMapping("/api/courses/{id}/students")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public List<CourseStudentResponse> courseStudents(@AuthenticationPrincipal CurrentUser user,
                                                      @PathVariable Long id) {
        return enrollmentService.studentsOf(user, id);
    }

    @GetMapping("/api/timetable")
    @PreAuthorize("hasAnyRole('TEACHER','STUDENT','PARENT')")
    public List<TimetableEntry> timetable(@AuthenticationPrincipal CurrentUser user) {
        return timetableService.forUser(user);
    }
}
