package me.asell.classlink.exam;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import me.asell.classlink.audit.AuditService;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.course.Course;
import me.asell.classlink.course.CourseService;
import me.asell.classlink.exam.dto.MarkRow;
import me.asell.classlink.exam.dto.MarksGrid;
import me.asell.classlink.exam.dto.PaperRequest;
import me.asell.classlink.exam.dto.PaperResponse;
import me.asell.classlink.exam.dto.SaveMarksRequest;
import me.asell.classlink.exam.dto.SaveMarksRequest.MarkInput;
import me.asell.classlink.notification.NotificationService;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.Student;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Papers and their marks. Who may change them (owner, or the class's teacher) is checked by the
 * controller's @PreAuthorize plus CourseService.findVisible (a teacher only reaches their own class).
 */
@Service
public class PaperService {

    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private final PaperRepository paperRepository;
    private final MarkRepository markRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseService courseService;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final Clock clock;

    public PaperService(PaperRepository paperRepository, MarkRepository markRepository,
                        EnrollmentRepository enrollmentRepository, CourseService courseService,
                        AuditService auditService, NotificationService notificationService, Clock clock) {
        this.paperRepository = paperRepository;
        this.markRepository = markRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.courseService = courseService;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    /** The class's papers, newest first, with statistics. */
    @Transactional(readOnly = true)
    public List<PaperResponse> list(CurrentUser user, Long courseId) {
        Course course = courseService.findVisible(user, courseId);
        List<Paper> papers = paperRepository.findByCourseIdOrderByHeldOnDescIdDesc(course.getId());
        Map<Long, List<BigDecimal>> scores = new HashMap<>();
        markRepository.findByPaperIds(papers.stream().map(Paper::getId).toList()).forEach(m ->
                scores.computeIfAbsent(m.getPaper().getId(), id -> new ArrayList<>()).add(m.getScore()));
        return papers.stream()
                .map(p -> PaperResponse.of(p, PaperStatistics.of(scores.getOrDefault(p.getId(), List.of()))))
                .toList();
    }

    @Transactional
    public PaperResponse create(CurrentUser user, Long courseId, PaperRequest request) {
        Course course = courseService.findVisible(user, courseId);
        Paper paper = paperRepository.save(
                new Paper(course, request.title().trim(), request.heldOn(), request.maxMarks(), user.id()));
        return PaperResponse.of(paper, PaperStatistics.of(List.of()));
    }

    @Transactional(readOnly = true)
    public PaperResponse get(CurrentUser user, Long id) {
        Paper paper = findVisible(user, id);
        return toResponse(paper, marksOf(paper));
    }

    /** Title and date can always change; the highest possible mark can't go below a mark given. */
    @Transactional
    public PaperResponse update(CurrentUser user, Long id, PaperRequest request) {
        Paper paper = lockVisible(user, id);
        List<Mark> marks = marksOf(paper);
        if (marks.stream().anyMatch(m -> m.getScore().compareTo(BigDecimal.valueOf(request.maxMarks())) > 0)) {
            throw new BadRequestException("Some marks are higher than " + request.maxMarks());
        }
        paper.change(request.title().trim(), request.heldOn(), request.maxMarks());
        return toResponse(paper, marks);
    }

    /** Only a paper nobody has a mark for yet, so no result can disappear. */
    @Transactional
    public void delete(CurrentUser user, Long id) {
        Paper paper = lockVisible(user, id);
        if (paper.isReleased() || markRepository.existsByPaperId(id)) {
            throw new ConflictException("Only a paper without marks can be deleted");
        }
        paperRepository.delete(paper);
    }

    /** Every student who should have sat the paper, and anyone who already has a mark. */
    @Transactional(readOnly = true)
    public MarksGrid grid(CurrentUser user, Long id) {
        Paper paper = findVisible(user, id);
        return toGrid(paper, marksOf(paper));
    }

    /**
     * Saves the whole grid. A row without a score removes the mark (absent). Once the results are
     * released, every change is written to the audit log.
     */
    @Transactional
    public MarksGrid saveMarks(CurrentUser user, Long id, SaveMarksRequest request) {
        Paper paper = lockVisible(user, id);
        Map<Long, Mark> marks = new HashMap<>();
        marksOf(paper).forEach(m -> marks.put(m.getStudent().getId(), m));
        Map<Long, Student> students = studentsOf(paper, marks.values());

        for (MarkInput input : request.marks()) {
            Student student = students.get(input.studentId());
            if (student == null) {
                throw new BadRequestException("A student in the list is not in this class");
            }
            String feedback = input.feedback() == null || input.feedback().isBlank() ? null : input.feedback().trim();
            Mark existing = marks.get(student.getId());
            if (input.score() == null) {
                if (feedback != null) {
                    throw new BadRequestException(student.getFullName() + ": feedback needs a mark");
                }
                if (existing != null) {
                    audit(paper, existing.getId(), student, existing.getScore(), existing.getFeedback(), null, null);
                    markRepository.delete(existing);
                    marks.remove(student.getId());
                }
                continue;
            }
            requireValidScore(paper, student, input.score());
            if (existing != null && existing.getScore().compareTo(input.score()) == 0
                    && Objects.equals(existing.getFeedback(), feedback)) {
                continue; // unchanged
            }
            Mark mark = existing != null ? existing : new Mark(paper, student);
            BigDecimal oldScore = existing == null ? null : existing.getScore();
            String oldFeedback = existing == null ? null : existing.getFeedback();
            mark.set(input.score(), feedback);
            markRepository.save(mark);
            marks.put(student.getId(), mark);
            audit(paper, mark.getId(), student, oldScore, oldFeedback, mark.getScore(), mark.getFeedback());
        }
        return toGrid(paper, List.copyOf(marks.values()));
    }

    /** Students and parents can see the marks from now on, and are told so. Can't be undone. */
    @Transactional
    public PaperResponse release(CurrentUser user, Long id) {
        Paper paper = lockVisible(user, id);
        if (paper.isReleased()) {
            throw new ConflictException("The results are already released");
        }
        List<Mark> marks = marksOf(paper);
        if (marks.isEmpty()) {
            throw new ConflictException("Enter marks before releasing the results");
        }
        paper.release(LocalDateTime.now(clock));
        notificationService.resultsReleased(paper, marks.stream().map(Mark::getStudent).toList());
        return toResponse(paper, marks);
    }

    // ---- Helpers ----

    private Paper findVisible(CurrentUser user, Long id) {
        Paper paper = paperRepository.findById(id).orElseThrow(() -> new NotFoundException("Paper not found"));
        courseService.findVisible(user, paper.getCourse().getId());
        return paper;
    }

    /** Loads and locks the paper, then checks the user may reach its class. */
    private Paper lockVisible(CurrentUser user, Long id) {
        Paper paper = paperRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Paper not found"));
        courseService.findVisible(user, paper.getCourse().getId());
        return paper;
    }

    private List<Mark> marksOf(Paper paper) {
        return markRepository.findByPaperIds(List.of(paper.getId()));
    }

    /** Students expected on the paper's date, plus those with a mark, by id. */
    private Map<Long, Student> studentsOf(Paper paper, Collection<Mark> marks) {
        Map<Long, Student> students = new LinkedHashMap<>();
        enrollmentRepository.findWithStudentByCourseIds(List.of(paper.getCourse().getId())).stream()
                .filter(e -> e.isExpectedOn(paper.getHeldOn()))
                .map(Enrollment::getStudent)
                .forEach(s -> students.put(s.getId(), s));
        marks.forEach(m -> students.putIfAbsent(m.getStudent().getId(), m.getStudent()));
        return students;
    }

    private MarksGrid toGrid(Paper paper, List<Mark> marks) {
        Map<Long, Mark> byStudent = new HashMap<>();
        marks.forEach(m -> byStudent.put(m.getStudent().getId(), m));
        List<MarkRow> rows = studentsOf(paper, marks).values().stream()
                .sorted(Comparator.comparing(Student::getFullName).thenComparing(Student::getId))
                .map(s -> {
                    Mark m = byStudent.get(s.getId());
                    return new MarkRow(s.getId(), s.getStudentCode(), s.getFullName(),
                            m == null ? null : m.getScore(), m == null ? null : m.getFeedback());
                })
                .toList();
        return new MarksGrid(toResponse(paper, marks), rows);
    }

    private static PaperResponse toResponse(Paper paper, List<Mark> marks) {
        return PaperResponse.of(paper, PaperStatistics.of(marks.stream().map(Mark::getScore).toList()));
    }

    private static void requireValidScore(Paper paper, Student student, BigDecimal score) {
        boolean inRange = score.signum() >= 0 && score.compareTo(BigDecimal.valueOf(paper.getMaxMarks())) <= 0;
        boolean halfMarks = score.multiply(TWO).stripTrailingZeros().scale() <= 0; // 12, 12.5 but not 12.25
        if (!inRange || !halfMarks) {
            throw new BadRequestException("%s: the mark must be between 0 and %d, in half marks"
                    .formatted(student.getFullName(), paper.getMaxMarks()));
        }
    }

    /**
     * Only once the results are released: before that the teacher is still entering them.
     * A null score means absent (no mark): before a mark was added, or after it was removed.
     */
    private void audit(Paper paper, Long markId, Student student, BigDecimal oldScore, String oldFeedback,
                       BigDecimal newScore, String newFeedback) {
        if (paper.isReleased()) {
            auditService.record("MARK_CHANGED", "mark", markId, markValue(paper, student, oldScore, oldFeedback),
                    markValue(paper, student, newScore, newFeedback), null);
        }
    }

    private static Map<String, Object> markValue(Paper paper, Student student, BigDecimal score, String feedback) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("student", student.getStudentCode());
        value.put("paper", paper.getCourse().getName() + ": " + paper.getTitle());
        value.put("score", score == null ? "ABSENT" : score.stripTrailingZeros().toPlainString());
        value.put("feedback", feedback);
        return value;
    }
}
