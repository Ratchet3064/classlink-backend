package me.asell.classlink.notification;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.common.PageResponse;
import me.asell.classlink.course.Course;
import me.asell.classlink.course.CourseSession;
import me.asell.classlink.exam.Paper;
import me.asell.classlink.fee.FeeInvoice;
import me.asell.classlink.notification.EmailNotifier.NotificationSaved;
import me.asell.classlink.notification.dto.NotificationResponse;
import me.asell.classlink.student.Student;
import me.asell.classlink.user.AppUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates notifications and reads them for their recipient. The texts of all notices are here.
 *
 * The create methods run inside the caller's transaction (MANDATORY): a notice is saved together
 * with the change it describes, or not at all.
 */
@Service
public class NotificationService {

    private static final int PAGE_SIZE = 20;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final NotificationRepository notificationRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public NotificationService(NotificationRepository notificationRepository, ApplicationEventPublisher events,
                               Clock clock) {
        this.notificationRepository = notificationRepository;
        this.events = events;
        this.clock = clock;
    }

    // ---- The notices ----

    /** F19: to the parent, when a session is closed or a mark is corrected to absent. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void absent(Student student, CourseSession session) {
        notify(student.getParent(), NotificationType.ABSENT, "Absent: " + session.getCourse().getName(),
                "%s was marked absent from %s on %s.".formatted(
                        student.getFullName(), session.getCourse().getName(), when(session)));
    }

    /** To the parent, when an absence is corrected to present after the session was closed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void absenceCorrected(Student student, CourseSession session) {
        notify(student.getParent(), NotificationType.ABSENCE_CORRECTED,
                "Correction: " + session.getCourse().getName(),
                "%s was present at %s on %s after all. Please ignore the absence notice.".formatted(
                        student.getFullName(), session.getCourse().getName(), when(session)));
    }

    /** F21: to every student who was expected, and their parents. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sessionCancelled(CourseSession session, List<Student> students) {
        String course = session.getCourse().getName();
        for (Recipient r : studentsAndParents(students)) {
            notify(r.user(), NotificationType.SESSION_CANCELLED, "Cancelled: " + course,
                    "%s %s on %s is cancelled. Reason: %s".formatted(
                            r.whose(), course, when(session), session.getNote()));
        }
    }

    /** F21: the same, after a move. {@code oldDate} and {@code oldStart} are from before the move. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sessionMoved(CourseSession session, LocalDate oldDate, LocalTime oldStart, List<Student> students) {
        String course = session.getCourse().getName();
        String hall = session.getHall() == null ? "" : " in " + session.getHall().getName();
        for (Recipient r : studentsAndParents(students)) {
            notify(r.user(), NotificationType.SESSION_MOVED, "Moved: " + course,
                    "%s %s on %s at %s has moved to %s, %s–%s%s. Reason: %s".formatted(
                            r.whose(), course, DAY.format(oldDate), oldStart, DAY.format(session.getDate()),
                            session.getStartTime(), session.getEndTime(), hall, session.getNote()));
        }
    }

    /** Marks are released: to the students who sat the paper and their parents. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void resultsReleased(Paper paper, List<Student> students) {
        String course = paper.getCourse().getName();
        for (Recipient r : studentsAndParents(students)) {
            notify(r.user(), NotificationType.RESULTS_RELEASED, "Results: " + course,
                    "%s results for %s (%s, %s) are out.".formatted(
                            r.possessive(), paper.getTitle(), course, DAY.format(paper.getHeldOn())));
        }
    }

    /** A teacher approved a month's progress summary: to the student and the parent. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void progressSummary(Student student, Course course, YearMonth month) {
        for (Recipient r : studentsAndParents(List.of(student))) {
            notify(r.user(), NotificationType.PROGRESS_SUMMARY, "Progress summary: " + course.getName(),
                    "%s progress summary for %s (%s) is ready.".formatted(
                            r.possessive(), course.getName(), MONTH.format(month)));
        }
    }

    /** F20: one notice per student, to the student and the parent, listing the overdue invoices. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void feesOverdue(Student student, List<FeeInvoice> invoices) {
        StringBuilder body = new StringBuilder();
        BigDecimal total = BigDecimal.ZERO;
        for (FeeInvoice invoice : invoices) {
            body.append("%s, %s: %s. ".formatted(
                    invoice.getCourse().getName(), MONTH.format(invoice.getMonth()), money(invoice.getAmount())));
            total = total.add(invoice.getAmount());
        }
        if (invoices.size() > 1) {
            body.append("Total ").append(money(total)).append(". ");
        }
        body.append("Please pay at the office.");
        String title = "Fees overdue for " + student.getFullName();
        notify(student.getUser(), NotificationType.FEES_OVERDUE, title, body.toString());
        notify(student.getParent(), NotificationType.FEES_OVERDUE, title, body.toString());
    }

    /**
     * Saves one notice and asks for it to be emailed once the transaction commits. Missing or
     * deactivated logins get nothing.
     */
    private void notify(AppUser user, NotificationType type, String title, String body) {
        if (user == null || !user.isActive()) {
            return;
        }
        notificationRepository.save(new Notification(user.getId(), type, title, body));
        events.publishEvent(new NotificationSaved(user.getId(), user.getEmail(), title, body));
    }

    // ---- Reading, for the recipient only ----

    /** Newest first. */
    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> mine(Long userId, int page) {
        return PageResponse.of(notificationRepository.findByRecipientUserId(userId,
                        PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by(Sort.Direction.DESC, "id"))),
                NotificationResponse::of);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notificationRepository.countByRecipientUserIdAndReadAtIsNull(userId);
    }

    /** Someone else's notification is "not found", the same as one that doesn't exist. */
    @Transactional
    public NotificationResponse markRead(Long userId, Long id) {
        Notification notification = notificationRepository.findByIdAndRecipientUserId(id, userId)
                .orElseThrow(() -> new NotFoundException("Notification not found"));
        notification.markRead(LocalDateTime.now(clock));
        return NotificationResponse.of(notification);
    }

    @Transactional
    public void markAllRead(Long userId) {
        LocalDateTime now = LocalDateTime.now(clock);
        notificationRepository.findByRecipientUserIdAndReadAtIsNull(userId).forEach(n -> n.markRead(now));
    }

    // ---- Helpers ----

    /** A student's own login, or a parent with the names of their children in this list. */
    private record Recipient(AppUser user, List<String> children) {

        /** "Your" for the student; "Kasun's" or "Kasun and Dilini's" for a parent. */
        String possessive() {
            return children.isEmpty() ? "Your" : String.join(" and ", children) + "'s";
        }

        String whose() {
            return possessive() + " class";
        }
    }

    /** One entry per login, so a parent of two children in the class gets one notice. */
    private static List<Recipient> studentsAndParents(List<Student> students) {
        Map<Long, Recipient> byUser = new LinkedHashMap<>();
        for (Student student : students) {
            if (student.getUser() != null) {
                byUser.putIfAbsent(student.getUser().getId(), new Recipient(student.getUser(), List.of()));
            }
            if (student.getParent() != null) {
                byUser.computeIfAbsent(student.getParent().getId(),
                        id -> new Recipient(student.getParent(), new ArrayList<>()))
                        .children().add(student.getFullName());
            }
        }
        return List.copyOf(byUser.values());
    }

    private static String when(CourseSession session) {
        return DAY.format(session.getDate()) + " at " + session.getStartTime();
    }

    private static String money(BigDecimal amount) {
        return String.format(Locale.ROOT, "LKR %,.2f", amount); // LKR 2,500.00
    }
}
