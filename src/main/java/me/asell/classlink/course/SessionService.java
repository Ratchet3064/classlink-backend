package me.asell.classlink.course;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import me.asell.classlink.attendance.AttendanceRepository;
import me.asell.classlink.attendance.AttendanceStatus;
import me.asell.classlink.audit.AuditService;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.course.dto.MoveSessionRequest;
import me.asell.classlink.course.dto.SessionResponse;
import me.asell.classlink.course.dto.UpcomingSession;
import me.asell.classlink.notification.NotificationService;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.EnrollmentStatus;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.user.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Listing, cancelling and moving class sessions. SessionGenerator creates them. */
@Service
public class SessionService {

    /** "Next 2 weeks" on the timetable page. */
    private static final int UPCOMING_DAYS = 14;

    private final CourseSessionRepository sessionRepository;
    private final CourseRepository courseRepository;
    private final HallRepository hallRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final StudentRepository studentRepository;
    private final AttendanceRepository attendanceRepository;
    private final CourseService courseService;
    private final InstituteService instituteService;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final Clock clock;

    public SessionService(CourseSessionRepository sessionRepository, CourseRepository courseRepository,
                          HallRepository hallRepository, EnrollmentRepository enrollmentRepository,
                          StudentRepository studentRepository, AttendanceRepository attendanceRepository,
                          CourseService courseService, InstituteService instituteService,
                          AuditService auditService, NotificationService notificationService, Clock clock) {
        this.sessionRepository = sessionRepository;
        this.courseRepository = courseRepository;
        this.hallRepository = hallRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.studentRepository = studentRepository;
        this.attendanceRepository = attendanceRepository;
        this.courseService = courseService;
        this.instituteService = instituteService;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    /** One day's sessions. A teacher gets only their own. */
    @Transactional(readOnly = true)
    public List<SessionResponse> onDate(CurrentUser user, LocalDate date) {
        Long teacherId = user.role() == Role.TEACHER ? user.id() : null;
        return toResponses(sessionRepository.findByDate(date == null ? LocalDate.now(clock) : date, teacherId));
    }

    /** All sessions of one class, newest first. */
    @Transactional(readOnly = true)
    public List<SessionResponse> ofCourse(CurrentUser user, Long courseId) {
        Course course = courseService.findVisible(user, courseId);
        return toResponses(sessionRepository.findByCourseIdOrderByDateDescStartTimeDesc(course.getId()));
    }

    @Transactional(readOnly = true)
    public SessionResponse get(CurrentUser user, Long id) {
        CourseSession session = sessionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Session not found"));
        courseService.findVisible(user, session.getCourse().getId());
        return toResponse(session);
    }

    /**
     * Loads and locks a session for a change, if this user may see its class. Call it first in the
     * transaction, so that what is read afterwards includes what others just saved.
     */
    public CourseSession lockVisible(CurrentUser user, Long id) {
        CourseSession session = sessionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Session not found"));
        courseService.findVisible(user, session.getCourse().getId());
        return session;
    }

    @Transactional
    public SessionResponse cancel(CurrentUser user, Long id, String reason) {
        CourseSession session = lockVisible(user, id);
        requireChangeable(session);
        Map<String, Object> before = auditValue(session);
        session.cancel(reason.trim());
        auditService.record("SESSION_CANCELLED", "course_session", id, before, auditValue(session), reason.trim());
        notificationService.sessionCancelled(session, expectedStudents(session));
        return toResponse(session);
    }

    /** Move to another date, time or hall. The institute lock stops two moves from taking the same hall. */
    @Transactional
    public SessionResponse move(CurrentUser user, Long id, MoveSessionRequest request) {
        instituteService.lockCurrent();
        CourseSession session = lockVisible(user, id);
        requireChangeable(session);
        if (!request.endTime().isAfter(request.startTime())) {
            throw new BadRequestException("The session must end after it starts");
        }
        if (!request.date().atTime(request.startTime()).isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("Choose a date and time that is still to come");
        }
        Hall hall = request.hallId() == null ? null : hallRepository.findById(request.hallId())
                .orElseThrow(() -> new BadRequestException("Hall not found"));
        requireFreeHall(session, hall, request);

        Map<String, Object> before = auditValue(session);
        LocalDate oldDate = session.getDate();
        LocalTime oldStart = session.getStartTime();
        List<Student> students = expectedStudents(session); // those expected on the old date
        session.move(request.date(), request.startTime(), request.endTime(), hall, request.reason().trim());
        auditService.record("SESSION_MOVED", "course_session", id, before, auditValue(session),
                request.reason().trim());
        notificationService.sessionMoved(session, oldDate, oldStart, students);
        return toResponse(session);
    }

    /** The next 2 weeks for a teacher, a student or a parent, including cancelled and moved sessions. */
    @Transactional(readOnly = true)
    public List<UpcomingSession> upcomingFor(CurrentUser user) {
        LocalDate from = LocalDate.now(clock);
        LocalDate to = from.plusDays(UPCOMING_DAYS - 1);
        if (user.role() == Role.TEACHER) {
            List<Long> courseIds = courseRepository.findByTeacherIdAndActiveTrueOrderByNameAsc(user.id()).stream()
                    .map(Course::getId).toList();
            return sessionRepository.findUpcoming(courseIds, from, to).stream()
                    .map(s -> UpcomingSession.of(s, null)).toList();
        }
        boolean parent = user.role() == Role.PARENT;
        List<Student> students = parent
                ? studentRepository.findByParentIdOrderByFullNameAsc(user.id())
                : studentRepository.findByUserId(user.id()).stream().toList();
        List<UpcomingSession> result = new ArrayList<>();
        for (Student student : students) {
            if (!student.isActive()) {
                continue;
            }
            List<Long> courseIds = enrollmentRepository
                    .findByStudentIdInAndStatus(List.of(student.getId()), EnrollmentStatus.ACTIVE).stream()
                    .map(e -> e.getCourse().getId()).toList();
            sessionRepository.findUpcoming(courseIds, from, to)
                    .forEach(s -> result.add(UpcomingSession.of(s, parent ? student.getFullName() : null)));
        }
        result.sort(Comparator.comparing(UpcomingSession::date).thenComparing(UpcomingSession::startTime));
        return result;
    }

    public SessionResponse toResponse(CourseSession session) {
        return toResponses(List.of(session)).get(0);
    }

    /** Adds the numbers of students with one query for all marks and one for all enrolments. */
    private List<SessionResponse> toResponses(List<CourseSession> sessions) {
        if (sessions.isEmpty()) {
            return List.of();
        }
        Map<Long, Integer> present = new HashMap<>();
        Map<Long, Integer> marked = new HashMap<>();
        attendanceRepository.countBySession(sessions.stream().map(CourseSession::getId).toList()).forEach(row -> {
            marked.merge(row.getSessionId(), (int) row.getStudents(), Integer::sum);
            if (row.getStatus() == AttendanceStatus.PRESENT) {
                present.put(row.getSessionId(), (int) row.getStudents());
            }
        });
        Map<Long, List<Enrollment>> enrollments = enrollmentRepository
                .findWithStudentByCourseIds(sessions.stream().map(s -> s.getCourse().getId()).distinct().toList())
                .stream().collect(Collectors.groupingBy(e -> e.getCourse().getId()));
        LocalDate today = LocalDate.now(clock);
        return sessions.stream().map(s -> {
            int markedCount = marked.getOrDefault(s.getId(), 0);
            // A closed session is complete: everyone who should have been there has a mark.
            int expected = s.getStatus() == SessionStatus.CLOSED ? markedCount
                    : (int) enrollments.getOrDefault(s.getCourse().getId(), List.of()).stream()
                            .filter(e -> e.isExpectedOn(s.getDate())).count();
            return SessionResponse.of(s, present.getOrDefault(s.getId(), 0), markedCount, expected, today);
        }).toList();
    }

    /** The students who should be at this session (see Enrollment.isExpectedOn). */
    private List<Student> expectedStudents(CourseSession session) {
        return enrollmentRepository.findWithStudentByCourseIds(List.of(session.getCourse().getId())).stream()
                .filter(e -> e.isExpectedOn(session.getDate()))
                .map(Enrollment::getStudent)
                .toList();
    }

    private void requireChangeable(CourseSession session) {
        if (session.getStatus() != SessionStatus.SCHEDULED) {
            throw new ConflictException(session.getStatus() == SessionStatus.CLOSED
                    ? "This session is already closed" : "This session is already cancelled");
        }
        if (attendanceRepository.existsBySessionId(session.getId())) {
            throw new ConflictException("Attendance has already been marked for this session");
        }
    }

    /** Times are compared in Java, not in SQL, to keep the query simple. */
    private void requireFreeHall(CourseSession session, Hall hall, MoveSessionRequest request) {
        if (hall == null) {
            return;
        }
        for (CourseSession other : sessionRepository.findByHallIdAndDate(hall.getId(), request.date())) {
            boolean overlaps = request.startTime().isBefore(other.getEndTime())
                    && request.endTime().isAfter(other.getStartTime());
            if (overlaps && other.getStatus() != SessionStatus.CANCELLED && !other.getId().equals(session.getId())) {
                throw new ConflictException("%s is taken by %s from %s to %s".formatted(hall.getName(),
                        other.getCourse().getName(), other.getStartTime(), other.getEndTime()));
            }
        }
    }

    private static Map<String, Object> auditValue(CourseSession session) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("class", session.getCourse().getName());
        value.put("date", session.getDate().toString());
        value.put("time", session.getStartTime() + "-" + session.getEndTime());
        value.put("hall", session.getHall() == null ? null : session.getHall().getName());
        value.put("status", session.getStatus());
        return value;
    }
}
