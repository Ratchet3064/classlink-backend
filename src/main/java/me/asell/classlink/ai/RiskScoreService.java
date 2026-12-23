package me.asell.classlink.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import me.asell.classlink.ai.RiskRules.Assessment;
import me.asell.classlink.ai.RiskRules.Facts;
import me.asell.classlink.ai.RiskRules.PaperScore;
import me.asell.classlink.ai.dto.AtRiskStudent;
import me.asell.classlink.ai.dto.AtRiskStudent.Explanation;
import me.asell.classlink.attendance.AttendanceRepository;
import me.asell.classlink.attendance.AttendanceRepository.StudentCount;
import me.asell.classlink.attendance.AttendanceStatus;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.exam.Mark;
import me.asell.classlink.exam.MarkRepository;
import me.asell.classlink.exam.Paper;
import me.asell.classlink.exam.PaperRepository;
import me.asell.classlink.exam.PaperStatistics;
import me.asell.classlink.fee.FeeInvoice;
import me.asell.classlink.fee.FeeInvoiceRepository;
import me.asell.classlink.fee.FeeRules;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.user.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A1: at-risk students. Gathers the facts for each current student, scores them with RiskRules, and
 * (on request) asks the AI to explain one student's reasons.
 *
 * Owner and office see every class and overdue fees. A teacher sees only their own classes and no
 * fees (teachers never see fees), so the same student can have a different score for a teacher.
 */
@Service
public class RiskScoreService {

    static final int ATTENDANCE_DAYS = 28;
    static final int PAPER_MONTHS = 3;

    private final EnrollmentRepository enrollmentRepository;
    private final AttendanceRepository attendanceRepository;
    private final FeeInvoiceRepository feeInvoiceRepository;
    private final PaperRepository paperRepository;
    private final MarkRepository markRepository;
    private final StudentRepository studentRepository;
    private final AiDraftRepository aiDraftRepository;
    private final AiWriter aiWriter;
    private final AiDailyLimit aiDailyLimit;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public RiskScoreService(EnrollmentRepository enrollmentRepository, AttendanceRepository attendanceRepository,
                            FeeInvoiceRepository feeInvoiceRepository, PaperRepository paperRepository,
                            MarkRepository markRepository, StudentRepository studentRepository,
                            AiDraftRepository aiDraftRepository, AiWriter aiWriter, AiDailyLimit aiDailyLimit,
                            TransactionTemplate transactions, ObjectMapper objectMapper, Clock clock) {
        this.aiDailyLimit = aiDailyLimit;
        this.enrollmentRepository = enrollmentRepository;
        this.attendanceRepository = attendanceRepository;
        this.feeInvoiceRepository = feeInvoiceRepository;
        this.paperRepository = paperRepository;
        this.markRepository = markRepository;
        this.studentRepository = studentRepository;
        this.aiDraftRepository = aiDraftRepository;
        this.aiWriter = aiWriter;
        this.transactions = transactions;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Flagged students, highest score first. */
    @Transactional(readOnly = true)
    public List<AtRiskStudent> list(CurrentUser user) {
        return list(user, LocalDate.now(clock));
    }

    /** The list as it would be on {@code today}: tests use it to look ahead (e.g. fees becoming overdue). */
    @Transactional(readOnly = true)
    public List<AtRiskStudent> list(CurrentUser user, LocalDate today) {
        List<Flagged> flagged = flagged(user, today);
        Map<Long, Explanation> explanations = new HashMap<>();
        if (!flagged.isEmpty()) {
            aiDraftRepository.findByTypeAndCreatedByAndStudentIdInOrderByIdDesc(AiDraftType.RISK_EXPLANATION,
                            user.id(), flagged.stream().map(f -> f.student().getId()).toList())
                    .forEach(d -> explanations.putIfAbsent(d.getStudent().getId(),
                            new Explanation(d.getId(), d.getContent(), d.getCreatedAt())));
        }
        return flagged.stream().map(f -> new AtRiskStudent(f.student().getId(), f.student().getStudentCode(),
                f.student().getFullName(), f.student().getGrade(), f.courses(), f.assessment().score(),
                f.assessment().reasons(), explanations.get(f.student().getId()))).toList();
    }

    /**
     * Asks the AI to explain why one flagged student is at risk, for the person asking. The facts are
     * gathered in one short transaction, the AI is asked with no transaction open (it can take a while)
     * and the text is saved in a second short transaction.
     */
    public Explanation explain(CurrentUser user, Long studentId) {
        String input = transactions.execute(status -> {
            Flagged f = flagged(user, LocalDate.now(clock)).stream().filter(x -> x.student().getId().equals(studentId)).findFirst()
                    .orElseThrow(() -> new ConflictException("This student is not on the at-risk list"));
            Map<String, Object> facts = new LinkedHashMap<>();
            facts.put("firstName", AiFacts.firstName(f.student().getFullName()));
            facts.put("grade", f.student().getGrade());
            facts.put("examLevel", AiFacts.examLevel(f.student().getGrade()));
            facts.put("subjects", f.subjects());
            facts.put("reasons", f.assessment().reasons());
            aiDailyLimit.check();
            return AiFacts.json(objectMapper, facts);
        });

        String text = aiWriter.write(AiDraftType.RISK_EXPLANATION, Prompts.RISK_EXPLANATION, input);

        return transactions.execute(status -> {
            Student student = studentRepository.findById(studentId)
                    .orElseThrow(() -> new NotFoundException("Student not found"));
            AiDraft draft = aiDraftRepository.save(new AiDraft(AiDraftType.RISK_EXPLANATION, null, student, null,
                    null, "At-risk explanation", input, text, user.id(), LocalDateTime.now(clock)));
            return new Explanation(draft.getId(), draft.getContent(), draft.getCreatedAt());
        });
    }

    // ---- Gathering the facts ----

    /** A flagged student, with the names and subjects of their classes this user can see. */
    private record Flagged(Student student, List<String> courses, List<String> subjects, Assessment assessment) {
    }

    /** One paper the student sat, for the paper rules. */
    private record Sat(LocalDate heldOn, Long paperId, String title, BigDecimal percent) {
    }

    /** Call inside a transaction. */
    private List<Flagged> flagged(CurrentUser user, LocalDate today) {
        boolean teacher = user.role() == Role.TEACHER;

        // Who: current enrolments, only in the teacher's own classes for a teacher.
        Map<Long, Student> students = new LinkedHashMap<>();
        Map<Long, Set<String>> courseNames = new HashMap<>();
        Map<Long, Set<String>> subjects = new HashMap<>();
        Set<Long> courseIds = new HashSet<>();
        for (Enrollment e : enrollmentRepository.findCurrentWithStudentAndCourse()) {
            if (teacher && !e.getCourse().getTeacher().getId().equals(user.id())) {
                continue;
            }
            Long id = e.getStudent().getId();
            students.put(id, e.getStudent());
            courseNames.computeIfAbsent(id, k -> new TreeSet<>()).add(e.getCourse().getName());
            subjects.computeIfAbsent(id, k -> new TreeSet<>()).add(e.getCourse().getSubject());
            courseIds.add(e.getCourse().getId());
        }
        if (students.isEmpty()) {
            return List.of();
        }

        // Attendance: closed sessions of the last 4 weeks, in these classes.
        Map<Long, int[]> attendance = new HashMap<>(); // student -> {present, sessions}
        for (StudentCount c : attendanceRepository.countClosedByStudentBetween(
                today.minusDays(ATTENDANCE_DAYS - 1), today)) {
            if (!students.containsKey(c.getStudentId()) || !courseIds.contains(c.getCourseId())) {
                continue;
            }
            int[] counts = attendance.computeIfAbsent(c.getStudentId(), k -> new int[2]);
            if (c.getStatus() == AttendanceStatus.PRESENT) {
                counts[0] += (int) c.getSessions();
            }
            counts[1] += (int) c.getSessions();
        }

        // Fees: overdue invoices, for the owner and office only.
        Map<Long, Integer> overdue = new HashMap<>();
        if (!teacher) {
            for (FeeInvoice invoice : feeInvoiceRepository.findUnpaidUpTo(YearMonth.from(today))) {
                if (FeeRules.isOverdue(invoice, today)) {
                    overdue.merge(invoice.getStudent().getId(), 1, Integer::sum);
                }
            }
        }

        // Papers: the ones each student sat in the last 3 months, in these classes, oldest first.
        List<Paper> papers = paperRepository.findHeldBetween(today.minusMonths(PAPER_MONTHS), today).stream()
                .filter(p -> courseIds.contains(p.getCourse().getId()))
                .toList();
        Map<Long, List<Sat>> sat = new HashMap<>();
        if (!papers.isEmpty()) {
            for (Mark m : markRepository.findByPaperIds(papers.stream().map(Paper::getId).toList())) {
                Paper p = m.getPaper();
                sat.computeIfAbsent(m.getStudent().getId(), k -> new ArrayList<>()).add(new Sat(p.getHeldOn(),
                        p.getId(), p.getTitle(), PaperStatistics.percent(m.getScore(), p.getMaxMarks())));
            }
        }

        List<Flagged> result = new ArrayList<>();
        for (Student student : students.values()) {
            int[] counts = attendance.getOrDefault(student.getId(), new int[2]);
            List<Sat> own = new ArrayList<>(sat.getOrDefault(student.getId(), List.of()));
            own.sort(Comparator.comparing(Sat::heldOn).thenComparing(Sat::paperId));
            PaperScore latest = null;
            BigDecimal earlierAverage = null;
            if (!own.isEmpty()) {
                Sat last = own.get(own.size() - 1);
                latest = new PaperScore(last.title(), last.percent());
                earlierAverage = average(own.subList(0, own.size() - 1));
            }
            Assessment assessment = RiskRules.assess(new Facts(counts[0], counts[1],
                    teacher ? null : overdue.getOrDefault(student.getId(), 0), latest, earlierAverage));
            if (assessment.flagged()) {
                result.add(new Flagged(student, List.copyOf(courseNames.get(student.getId())),
                        List.copyOf(subjects.get(student.getId())), assessment));
            }
        }
        result.sort(Comparator.comparing((Flagged f) -> -f.assessment().score())
                .thenComparing(f -> f.student().getFullName()));
        return result;
    }

    /** The average of these papers' percentages, or null if there are none. */
    private static BigDecimal average(List<Sat> papers) {
        if (papers.isEmpty()) {
            return null;
        }
        BigDecimal sum = papers.stream().map(Sat::percent).reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(papers.size()), 1, RoundingMode.HALF_UP);
    }
}
