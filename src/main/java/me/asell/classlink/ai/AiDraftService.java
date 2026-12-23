package me.asell.classlink.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import me.asell.classlink.ai.dto.AiDraftResponse;
import me.asell.classlink.ai.dto.PaperDraftRequest;
import me.asell.classlink.attendance.AttendanceRepository;
import me.asell.classlink.attendance.AttendanceRepository.StudentCount;
import me.asell.classlink.attendance.AttendanceStatus;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.course.Course;
import me.asell.classlink.course.CourseService;
import me.asell.classlink.exam.Mark;
import me.asell.classlink.exam.MarkRepository;
import me.asell.classlink.exam.Paper;
import me.asell.classlink.exam.PaperRepository;
import me.asell.classlink.exam.PaperStatistics;
import me.asell.classlink.notification.NotificationService;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.Student;
import me.asell.classlink.tenant.InstituteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A2 progress summaries and A3 feedback and paper drafts, and their review by the teacher.
 *
 * Writing a draft takes three steps: (1) gather the facts in a short transaction, (2) ask the AI with
 * no transaction open, because that can take a while and should not hold a database connection, and
 * (3) save the draft in a second short transaction, checking again whatever could have changed.
 *
 * Only the owner and the class's teacher get here (controller @PreAuthorize + CourseService.findVisible).
 */
@Service
public class AiDraftService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final Set<AiDraftStatus> NOT_REJECTED = Set.of(AiDraftStatus.DRAFT, AiDraftStatus.APPROVED);
    private static final int EARLIER_PAPERS = 5;
    private static final int FEEDBACK_MAX = 1000; // the size of mark.feedback

    private final AiDraftRepository aiDraftRepository;
    private final CourseService courseService;
    private final EnrollmentRepository enrollmentRepository;
    private final AttendanceRepository attendanceRepository;
    private final PaperRepository paperRepository;
    private final MarkRepository markRepository;
    private final NotificationService notificationService;
    private final InstituteService instituteService;
    private final AiWriter aiWriter;
    private final AiDailyLimit aiDailyLimit;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AiDraftService(AiDraftRepository aiDraftRepository, CourseService courseService,
                          EnrollmentRepository enrollmentRepository, AttendanceRepository attendanceRepository,
                          PaperRepository paperRepository, MarkRepository markRepository,
                          NotificationService notificationService, InstituteService instituteService,
                          AiWriter aiWriter, AiDailyLimit aiDailyLimit, TransactionTemplate transactions,
                          ObjectMapper objectMapper, Clock clock) {
        this.aiDailyLimit = aiDailyLimit;
        this.aiDraftRepository = aiDraftRepository;
        this.courseService = courseService;
        this.enrollmentRepository = enrollmentRepository;
        this.attendanceRepository = attendanceRepository;
        this.paperRepository = paperRepository;
        this.markRepository = markRepository;
        this.notificationService = notificationService;
        this.instituteService = instituteService;
        this.aiWriter = aiWriter;
        this.transactions = transactions;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    // ---- A2: progress summary for one student, one class, one month ----

    public AiDraftResponse draftSummary(CurrentUser user, Long courseId, Long studentId, YearMonth month) {
        if (month.isAfter(YearMonth.now(clock))) {
            throw new BadRequestException("Choose this month or an earlier one");
        }
        String input = transactions.execute(status -> {
            Course course = courseService.findVisible(user, courseId);
            Student student = studentInCourse(studentId, course);
            requireNoSummary(course, student, month);
            Map<String, Object> facts = summaryFacts(course, student, month);
            aiDailyLimit.check();
            return AiFacts.json(objectMapper, facts);
        });

        String text = aiWriter.write(AiDraftType.PROGRESS_SUMMARY, Prompts.PROGRESS_SUMMARY, input);

        return transactions.execute(status -> {
            instituteService.lockCurrent(); // two teachers can't save a summary for the same month at once
            Course course = courseService.findVisible(user, courseId);
            Student student = studentInCourse(studentId, course);
            requireNoSummary(course, student, month);
            AiDraft draft = aiDraftRepository.save(new AiDraft(AiDraftType.PROGRESS_SUMMARY, course, student, null,
                    month, "Progress summary, " + MONTH.format(month), input, text, user.id(), LocalDateTime.now(clock)));
            return AiDraftResponse.of(draft);
        });
    }

    /**
     * The month's attendance and released papers in this class. Nothing about other students but averages.
     * Public for the demo builder, whose pre-written examples keep the same facts as a real summary.
     */
    public Map<String, Object> summaryFacts(Course course, Student student, YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        int present = 0;
        int sessions = 0;
        for (StudentCount c : attendanceRepository.countClosedByStudentBetween(from, to)) {
            if (c.getStudentId().equals(student.getId()) && c.getCourseId().equals(course.getId())) {
                sessions += (int) c.getSessions();
                if (c.getStatus() == AttendanceStatus.PRESENT) {
                    present += (int) c.getSessions();
                }
            }
        }

        Enrollment enrollment = enrollmentRepository.findByStudentIdAndCourseId(student.getId(), course.getId())
                .orElseThrow();
        List<Paper> papers = paperRepository.findByCourseIdOrderByHeldOnAscIdAsc(course.getId()).stream()
                .filter(p -> p.isReleased() && YearMonth.from(p.getHeldOn()).equals(month))
                .toList();
        Map<Long, List<Mark>> marks = marksByPaper(papers);
        List<Map<String, Object>> paperFacts = new ArrayList<>();
        for (Paper paper : papers) {
            List<Mark> paperMarks = marks.getOrDefault(paper.getId(), List.of());
            Mark own = ownMark(paperMarks, student);
            if (own == null && !enrollment.isExpectedOn(paper.getHeldOn())) {
                continue; // before the student joined
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("title", paper.getTitle());
            p.put("heldOn", paper.getHeldOn());
            p.put("maxMarks", paper.getMaxMarks());
            p.put("score", own == null ? "absent" : own.getScore());
            p.put("percent", own == null ? null : PaperStatistics.percent(own.getScore(), paper.getMaxMarks()));
            p.put("classAveragePercent", classAveragePercent(paper, paperMarks));
            p.put("teacherFeedback", own == null ? null : own.getFeedback());
            paperFacts.add(p);
        }
        if (sessions == 0 && paperFacts.isEmpty()) {
            throw new ConflictException("No closed sessions or released papers for "
                    + student.getFullName() + " in " + MONTH.format(month));
        }

        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("firstName", AiFacts.firstName(student.getFullName()));
        facts.put("subject", course.getSubject());
        facts.put("grade", course.getGrade());
        facts.put("examLevel", AiFacts.examLevel(course.getGrade()));
        facts.put("month", MONTH.format(month));
        facts.put("sessionsAttended", present);
        facts.put("sessionsHeld", sessions);
        facts.put("papers", paperFacts);
        return facts;
    }

    private void requireNoSummary(Course course, Student student, YearMonth month) {
        if (aiDraftRepository.existsByTypeAndCourseIdAndStudentIdAndMonthAndStatusIn(AiDraftType.PROGRESS_SUMMARY,
                course.getId(), student.getId(), month, NOT_REJECTED)) {
            throw new ConflictException("There is already a summary for %s for %s"
                    .formatted(student.getFullName(), MONTH.format(month)));
        }
    }

    // ---- A3: feedback on one mark ----

    public AiDraftResponse draftFeedback(CurrentUser user, Long paperId, Long studentId) {
        String input = transactions.execute(status -> {
            Paper paper = visiblePaper(user, paperId);
            List<Mark> marks = markRepository.findByPaperIds(List.of(paper.getId()));
            Mark own = ownMark(marks, studentId);
            if (own == null) {
                throw new ConflictException("Save a mark for this student first");
            }
            aiDailyLimit.check();
            return AiFacts.json(objectMapper, feedbackFacts(paper, marks, own));
        });

        String text = aiWriter.write(AiDraftType.FEEDBACK, Prompts.FEEDBACK, input);

        return transactions.execute(status -> {
            Paper paper = visiblePaper(user, paperId);
            Mark own = ownMark(markRepository.findByPaperIds(List.of(paper.getId())), studentId);
            if (own == null) {
                throw new ConflictException("The mark was removed while the feedback was being written");
            }
            AiDraft draft = aiDraftRepository.save(new AiDraft(AiDraftType.FEEDBACK, paper.getCourse(),
                    own.getStudent(), paper, null, "Feedback: " + paper.getTitle(), input,
                    shorten(text, FEEDBACK_MAX), user.id(), LocalDateTime.now(clock)));
            return AiDraftResponse.of(draft);
        });
    }

    private Map<String, Object> feedbackFacts(Paper paper, List<Mark> marks, Mark own) {
        Course course = paper.getCourse();
        // The student's results on the class's earlier papers, oldest first (the last few).
        List<Paper> earlier = paperRepository.findByCourseIdOrderByHeldOnAscIdAsc(course.getId()).stream()
                .takeWhile(p -> !p.getId().equals(paper.getId()))
                .toList();
        Map<Long, List<Mark>> earlierMarks = marksByPaper(earlier);
        List<BigDecimal> earlierPercents = new ArrayList<>();
        for (Paper p : earlier) {
            Mark m = ownMark(earlierMarks.getOrDefault(p.getId(), List.of()), own.getStudent());
            if (m != null) {
                earlierPercents.add(PaperStatistics.percent(m.getScore(), p.getMaxMarks()));
            }
        }
        if (earlierPercents.size() > EARLIER_PAPERS) {
            earlierPercents = earlierPercents.subList(earlierPercents.size() - EARLIER_PAPERS, earlierPercents.size());
        }

        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("firstName", AiFacts.firstName(own.getStudent().getFullName()));
        facts.put("subject", course.getSubject());
        facts.put("grade", course.getGrade());
        facts.put("examLevel", AiFacts.examLevel(course.getGrade()));
        facts.put("paper", paper.getTitle());
        facts.put("score", own.getScore());
        facts.put("maxMarks", paper.getMaxMarks());
        facts.put("percent", PaperStatistics.percent(own.getScore(), paper.getMaxMarks()));
        facts.put("classAveragePercent", classAveragePercent(paper, marks));
        facts.put("earlierPercents", earlierPercents);
        return facts;
    }

    // ---- A3: a new paper and its marking guide ----

    public AiDraftResponse draftPaper(CurrentUser user, Long courseId, PaperDraftRequest request) {
        String topic = request.topic().trim();
        String notes = request.notes() == null || request.notes().isBlank() ? null : request.notes().trim();
        String input = transactions.execute(status -> {
            Course course = courseService.findVisible(user, courseId);
            Map<String, Object> facts = new LinkedHashMap<>();
            facts.put("subject", course.getSubject());
            facts.put("grade", course.getGrade());
            facts.put("examLevel", AiFacts.examLevel(course.getGrade()));
            facts.put("topic", topic);
            facts.put("questions", request.questions());
            facts.put("maxMarks", request.maxMarks());
            facts.put("teacherNotes", notes);
            aiDailyLimit.check();
            return AiFacts.json(objectMapper, facts);
        });

        String text = aiWriter.write(AiDraftType.PAPER, Prompts.PAPER, input);

        return transactions.execute(status -> {
            Course course = courseService.findVisible(user, courseId);
            AiDraft draft = aiDraftRepository.save(new AiDraft(AiDraftType.PAPER, course, null, null, null,
                    topic, input, text, user.id(), LocalDateTime.now(clock)));
            return AiDraftResponse.of(draft);
        });
    }

    // ---- Review ----

    /** A class's drafts of one type, newest first; {@code month} only for summaries (null = all). */
    @Transactional(readOnly = true)
    public List<AiDraftResponse> list(CurrentUser user, Long courseId, AiDraftType type, YearMonth month) {
        Course course = courseService.findVisible(user, courseId);
        return aiDraftRepository.findForCourse(course.getId(), type, month).stream()
                .map(AiDraftResponse::of)
                .toList();
    }

    @Transactional(readOnly = true)
    public AiDraftResponse get(CurrentUser user, Long id) {
        return AiDraftResponse.of(reviewable(user, aiDraftRepository.findById(id)));
    }

    /** Saves the teacher's edits; the draft stays a draft. */
    @Transactional
    public AiDraftResponse edit(CurrentUser user, Long id, String content) {
        AiDraft draft = lockedDraft(user, id);
        draft.edit(checked(draft, content));
        return AiDraftResponse.of(draft);
    }

    /**
     * The teacher's final text is kept. An approved progress summary is from now on shown to the
     * student and the parent on My results, and they are told.
     */
    @Transactional
    public AiDraftResponse approve(CurrentUser user, Long id, String content) {
        AiDraft draft = lockedDraft(user, id);
        draft.approve(checked(draft, content), user.id(), LocalDateTime.now(clock));
        if (draft.getType() == AiDraftType.PROGRESS_SUMMARY) {
            notificationService.progressSummary(draft.getStudent(), draft.getCourse(), draft.getMonth());
        }
        return AiDraftResponse.of(draft);
    }

    @Transactional
    public AiDraftResponse reject(CurrentUser user, Long id) {
        AiDraft draft = lockedDraft(user, id);
        draft.reject(user.id(), LocalDateTime.now(clock));
        return AiDraftResponse.of(draft);
    }

    // ---- Helpers ----

    /**
     * A draft of a class this user may see. At-risk explanations have no class: they are not reviewed,
     * so they are "not found" here.
     */
    private AiDraft reviewable(CurrentUser user, Optional<AiDraft> found) {
        AiDraft draft = found.filter(d -> d.getCourse() != null)
                .orElseThrow(() -> new NotFoundException("Draft not found"));
        courseService.findVisible(user, draft.getCourse().getId());
        return draft;
    }

    /** Locked, visible and still a draft: approved and rejected drafts are final. */
    private AiDraft lockedDraft(CurrentUser user, Long id) {
        AiDraft draft = reviewable(user, aiDraftRepository.findByIdForUpdate(id));
        if (!draft.isDraft()) {
            throw new ConflictException("This draft was already " + draft.getStatus().name().toLowerCase(Locale.ROOT));
        }
        return draft;
    }

    private static String checked(AiDraft draft, String content) {
        String text = content.strip();
        if (draft.getType() == AiDraftType.FEEDBACK && text.length() > FEEDBACK_MAX) {
            throw new BadRequestException("Feedback can be at most " + FEEDBACK_MAX + " characters");
        }
        return text;
    }

    private Paper visiblePaper(CurrentUser user, Long paperId) {
        Paper paper = paperRepository.findById(paperId).orElseThrow(() -> new NotFoundException("Paper not found"));
        courseService.findVisible(user, paper.getCourse().getId());
        return paper;
    }

    /** A student who is or was in this class. */
    private Student studentInCourse(Long studentId, Course course) {
        return enrollmentRepository.findByStudentIdAndCourseId(studentId, course.getId())
                .map(Enrollment::getStudent)
                .orElseThrow(() -> new NotFoundException("This student is not in this class"));
    }

    private Map<Long, List<Mark>> marksByPaper(List<Paper> papers) {
        Map<Long, List<Mark>> byPaper = new HashMap<>();
        if (!papers.isEmpty()) {
            markRepository.findByPaperIds(papers.stream().map(Paper::getId).toList())
                    .forEach(m -> byPaper.computeIfAbsent(m.getPaper().getId(), k -> new ArrayList<>()).add(m));
        }
        return byPaper;
    }

    private static Mark ownMark(List<Mark> marks, Student student) {
        return ownMark(marks, student.getId());
    }

    private static Mark ownMark(List<Mark> marks, Long studentId) {
        return marks.stream().filter(m -> m.getStudent().getId().equals(studentId)).findFirst().orElse(null);
    }

    private static BigDecimal classAveragePercent(Paper paper, List<Mark> marks) {
        return PaperStatistics.percent(PaperStatistics.of(marks.stream().map(Mark::getScore).toList()).average(),
                paper.getMaxMarks());
    }

    /** Feedback must fit the mark's feedback box; the teacher can still edit it. */
    private static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
