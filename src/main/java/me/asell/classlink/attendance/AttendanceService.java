package me.asell.classlink.attendance;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import me.asell.classlink.attendance.dto.RosterEntry;
import me.asell.classlink.attendance.dto.ScanResponse;
import me.asell.classlink.attendance.dto.ScanResponse.ScanResult;
import me.asell.classlink.audit.AuditService;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.course.CourseSession;
import me.asell.classlink.course.CourseSessionRepository;
import me.asell.classlink.course.SessionService;
import me.asell.classlink.course.SessionStatus;
import me.asell.classlink.course.dto.SessionResponse;
import me.asell.classlink.fee.FeeStatus;
import me.asell.classlink.fee.InvoiceService;
import me.asell.classlink.notification.NotificationService;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.user.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Marking attendance. Every change first locks the session's row (SessionService.lockVisible), so
 * two door screens, or a scan and "Close session", never work on the same session at once.
 */
@Service
public class AttendanceService {

    private final AttendanceRepository attendanceRepository;
    private final CourseSessionRepository sessionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final StudentRepository studentRepository;
    private final SessionService sessionService;
    private final InvoiceService invoiceService;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final Clock clock;

    public AttendanceService(AttendanceRepository attendanceRepository, CourseSessionRepository sessionRepository,
                             EnrollmentRepository enrollmentRepository, StudentRepository studentRepository,
                             SessionService sessionService, InvoiceService invoiceService,
                             AuditService auditService, NotificationService notificationService, Clock clock) {
        this.attendanceRepository = attendanceRepository;
        this.sessionRepository = sessionRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.studentRepository = studentRepository;
        this.sessionService = sessionService;
        this.invoiceService = invoiceService;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    /**
     * One scan at the door. A wrong card is a normal answer here, not an error: the door screen
     * shows it and goes on. Unpaid fees only give a warning; the student is still marked present.
     */
    @Transactional
    public ScanResponse scan(CurrentUser user, Long sessionId, String rawCode) {
        CourseSession session = sessionService.lockVisible(user, sessionId);
        requireOpen(session);
        if (!session.getDate().equals(LocalDate.now(clock))) {
            throw new ConflictException("This session is not today");
        }
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        Student student = studentRepository.findByStudentCode(code).orElse(null);
        if (student == null) {
            return ScanResponse.unknownCode(code);
        }
        FeeStatus feeStatus = user.role() == Role.TEACHER ? null : invoiceService.feeStatus(student.getId());
        if (!isExpected(session, student.getId())) {
            return ScanResponse.of(ScanResult.NOT_ENROLLED, student, null, feeStatus);
        }
        Attendance attendance = findOrNew(session, student);
        if (attendance.getStatus() == AttendanceStatus.PRESENT) {
            return ScanResponse.of(ScanResult.ALREADY_MARKED, student, attendance.getMarkedAt(), feeStatus);
        }
        mark(attendance, AttendanceStatus.PRESENT, AttendanceMethod.DOOR, user.id());
        return ScanResponse.of(ScanResult.MARKED, student, attendance.getMarkedAt(), feeStatus);
    }

    /** The session's list: everyone who should be there, and everyone who is marked, by name. */
    @Transactional(readOnly = true)
    public List<RosterEntry> roster(CurrentUser user, Long sessionId) {
        sessionService.get(user, sessionId); // 404 or 403 if this user may not see it
        CourseSession session = sessionRepository.findById(sessionId).orElseThrow();
        List<RosterEntry> entries = new ArrayList<>(
                attendanceRepository.findBySessionWithStudent(sessionId).stream().map(RosterEntry::marked).toList());
        if (session.getStatus() != SessionStatus.CLOSED) {
            notMarkedYet(session).forEach(student -> entries.add(RosterEntry.notMarked(student)));
        }
        entries.sort(Comparator.comparing(RosterEntry::studentName).thenComparing(RosterEntry::studentId));
        return entries;
    }

    /** Mark by hand. Once the session is closed this is a correction, and goes into the audit log. */
    @Transactional
    public RosterEntry setStatus(CurrentUser user, Long sessionId, Long studentId, AttendanceStatus status) {
        CourseSession session = sessionService.lockVisible(user, sessionId);
        if (session.getStatus() == SessionStatus.CANCELLED) {
            throw new ConflictException("This session is cancelled");
        }
        requireNotFuture(session);
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new NotFoundException("Student not found"));
        Attendance attendance = findOrNew(session, student);
        AttendanceStatus before = attendance.getStatus();
        if (before == null && !isExpected(session, studentId)) {
            throw new NotFoundException("This student is not in this class");
        }
        if (before == status) {
            return RosterEntry.marked(attendance);
        }
        mark(attendance, status, AttendanceMethod.MANUAL, user.id());
        if (session.getStatus() == SessionStatus.CLOSED) {
            auditService.record("ATTENDANCE_CHANGED", "attendance", attendance.getId(),
                    auditValue(attendance, before), auditValue(attendance, status), null);
            // The parent was told about the absence when the session closed: tell them what changed.
            if (status == AttendanceStatus.ABSENT) {
                notificationService.absent(student, session);
            } else if (before == AttendanceStatus.ABSENT) {
                notificationService.absenceCorrected(student, session);
            }
        }
        return RosterEntry.marked(attendance);
    }

    /** Everyone who should have been there and isn't marked becomes absent. */
    @Transactional
    public SessionResponse close(CurrentUser user, Long sessionId) {
        CourseSession session = sessionService.lockVisible(user, sessionId);
        requireOpen(session);
        requireNotFuture(session);
        close(session, user.id());
        return sessionService.toResponse(session);
    }

    /**
     * For the nightly job: closes past sessions where at least one student was marked. Sessions
     * nobody marked stay open: the door screen was probably not used, and closing them would
     * report a whole class as absent.
     */
    @Transactional
    public int closeForgotten(LocalDate today) {
        int closed = 0;
        for (Long id : sessionRepository.findForgotten(today)) {
            CourseSession session = sessionRepository.findByIdForUpdate(id).orElseThrow();
            if (session.getStatus() == SessionStatus.SCHEDULED) {
                close(session, null);
                closed++;
            }
        }
        return closed;
    }

    private void close(CourseSession session, Long userId) {
        for (Student student : notMarkedYet(session)) {
            mark(new Attendance(session, student), AttendanceStatus.ABSENT, AttendanceMethod.AUTO, userId);
        }
        session.close();
        // Everyone absent now, also those marked absent by hand before closing, is told once, here.
        attendanceRepository.findBySessionWithStudent(session.getId()).stream()
                .filter(a -> a.getStatus() == AttendanceStatus.ABSENT)
                .forEach(a -> notificationService.absent(a.getStudent(), session));
    }

    private List<Student> notMarkedYet(CourseSession session) {
        Set<Long> marked = new HashSet<>();
        attendanceRepository.findBySessionWithStudent(session.getId())
                .forEach(a -> marked.add(a.getStudent().getId()));
        return enrollmentRepository.findWithStudentByCourseIds(List.of(session.getCourse().getId())).stream()
                .filter(e -> e.isExpectedOn(session.getDate()))
                .map(Enrollment::getStudent)
                .filter(student -> !marked.contains(student.getId()))
                .toList();
    }

    private boolean isExpected(CourseSession session, Long studentId) {
        return enrollmentRepository.findByStudentIdAndCourseId(studentId, session.getCourse().getId())
                .filter(e -> e.isExpectedOn(session.getDate())).isPresent();
    }

    private Attendance findOrNew(CourseSession session, Student student) {
        return attendanceRepository.findBySessionIdAndStudentId(session.getId(), student.getId())
                .orElseGet(() -> new Attendance(session, student));
    }

    private void mark(Attendance attendance, AttendanceStatus status, AttendanceMethod method, Long userId) {
        attendance.mark(status, method, LocalDateTime.now(clock), userId);
        attendanceRepository.save(attendance);
    }

    private static void requireOpen(CourseSession session) {
        if (session.getStatus() != SessionStatus.SCHEDULED) {
            throw new ConflictException(session.getStatus() == SessionStatus.CLOSED
                    ? "This session is closed" : "This session is cancelled");
        }
    }

    private void requireNotFuture(CourseSession session) {
        if (session.getDate().isAfter(LocalDate.now(clock))) {
            throw new ConflictException("This session has not been held yet");
        }
    }

    private static Map<String, Object> auditValue(Attendance attendance, AttendanceStatus status) {
        CourseSession session = attendance.getSession();
        return Map.of("student", attendance.getStudent().getStudentCode(), "class", session.getCourse().getName(),
                "date", session.getDate().toString(), "status", status == null ? "NOT MARKED" : status.name());
    }
}
