package me.asell.classlink.student;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.course.Course;
import me.asell.classlink.course.CourseRepository;
import me.asell.classlink.course.CourseService;
import me.asell.classlink.fee.InvoiceService;
import me.asell.classlink.student.dto.CourseStudentResponse;
import me.asell.classlink.student.dto.EnrollmentResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EnrollmentService {

    private final EnrollmentRepository enrollmentRepository;
    private final StudentRepository studentRepository;
    private final CourseRepository courseRepository;
    private final CourseService courseService;
    private final InvoiceService invoiceService;
    private final Clock clock;

    public EnrollmentService(EnrollmentRepository enrollmentRepository, StudentRepository studentRepository,
                             CourseRepository courseRepository, CourseService courseService,
                             InvoiceService invoiceService, Clock clock) {
        this.enrollmentRepository = enrollmentRepository;
        this.studentRepository = studentRepository;
        this.courseRepository = courseRepository;
        this.courseService = courseService;
        this.invoiceService = invoiceService;
        this.clock = clock;
    }

    /**
     * Enrol a student in a class. If they left the class before, they simply rejoin it.
     * Also creates this month's fee invoice, unless there already is one.
     */
    @Transactional
    public EnrollmentResponse enroll(Long studentId, Long courseId) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new NotFoundException("Student not found"));
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new NotFoundException("Class not found"));
        if (!course.isActive()) {
            throw new BadRequestException("This class is no longer running");
        }
        LocalDate today = LocalDate.now(clock);
        Enrollment enrollment = enrollmentRepository.findByStudentIdAndCourseId(studentId, courseId).orElse(null);
        if (enrollment == null) {
            enrollment = enrollmentRepository.save(new Enrollment(student, course, today));
        } else if (enrollment.getStatus() == EnrollmentStatus.ACTIVE) {
            throw new ConflictException("This student is already in this class");
        } else {
            enrollment.rejoin(today);
        }
        invoiceService.createForEnrollment(enrollment);
        return EnrollmentResponse.of(enrollment);
    }

    @Transactional
    public EnrollmentResponse leave(Long enrollmentId) {
        Enrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new NotFoundException("Enrolment not found"));
        if (enrollment.getStatus() == EnrollmentStatus.LEFT) {
            throw new ConflictException("This student has already left this class");
        }
        enrollment.leave(LocalDate.now(clock));
        return EnrollmentResponse.of(enrollment);
    }

    /** Students currently in a class. A teacher may only see their own class (checked by CourseService). */
    @Transactional(readOnly = true)
    public List<CourseStudentResponse> studentsOf(CurrentUser user, Long courseId) {
        Course course = courseService.findVisible(user, courseId);
        return enrollmentRepository.findByCourseIdAndStatusOrderByStudentFullNameAsc(course.getId(),
                        EnrollmentStatus.ACTIVE).stream()
                .map(CourseStudentResponse::of).toList();
    }
}
