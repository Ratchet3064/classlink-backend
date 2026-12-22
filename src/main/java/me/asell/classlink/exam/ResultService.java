package me.asell.classlink.exam;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import me.asell.classlink.ai.AiDraftRepository;
import me.asell.classlink.ai.AiDraftStatus;
import me.asell.classlink.ai.AiDraftType;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.course.Course;
import me.asell.classlink.course.CourseService;
import me.asell.classlink.exam.dto.CourseResults;
import me.asell.classlink.exam.dto.CourseResults.Summary;
import me.asell.classlink.exam.dto.PaperResult;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.user.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A student's results over time: for teachers and the office (all papers) and for students and parents. */
@Service
public class ResultService {

    private final PaperRepository paperRepository;
    private final MarkRepository markRepository;
    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseService courseService;
    private final InstituteService instituteService;
    private final AiDraftRepository aiDraftRepository;

    public ResultService(PaperRepository paperRepository, MarkRepository markRepository,
                         StudentRepository studentRepository, EnrollmentRepository enrollmentRepository,
                         CourseService courseService, InstituteService instituteService,
                         AiDraftRepository aiDraftRepository) {
        this.paperRepository = paperRepository;
        this.markRepository = markRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.courseService = courseService;
        this.instituteService = instituteService;
        this.aiDraftRepository = aiDraftRepository;
    }

    /** One student in one class, every paper and the rank (the teacher's progress page). */
    @Transactional(readOnly = true)
    public CourseResults inCourse(CurrentUser user, Long courseId, Long studentId) {
        Course course = courseService.findVisible(user, courseId);
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new NotFoundException("Student not found"));
        return resultsFor(course, student, false, true);
    }

    /** Every class of one student (the student page, owner and office). */
    @Transactional(readOnly = true)
    public List<CourseResults> ofStudent(Long studentId) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new NotFoundException("Student not found"));
        return enrollmentRepository.findByStudentIdOrderByStatusAscIdAsc(student.getId()).stream()
                .map(e -> resultsFor(e.getCourse(), student, false, true))
                .toList();
    }

    /**
     * A student's own results, or each child's for a parent: released papers only, and the rank only
     * if the institute shows ranks. Whose they are comes from the logged-in user, never the request.
     */
    @Transactional(readOnly = true)
    public List<CourseResults> mine(CurrentUser user) {
        List<Student> students = user.role() == Role.PARENT
                ? studentRepository.findByParentIdOrderByFullNameAsc(user.id())
                : studentRepository.findByUserId(user.id()).stream().toList();
        boolean showRank = instituteService.getCurrent().isShowRank();
        List<CourseResults> results = new ArrayList<>();
        for (Student student : students) {
            for (Enrollment e : enrollmentRepository.findByStudentIdOrderByStatusAscIdAsc(student.getId())) {
                results.add(resultsFor(e.getCourse(), student, true, showRank));
            }
        }
        return results;
    }

    /**
     * The papers of the class the student sat or should have sat (enrolled on that date), oldest first,
     * each with the class average. A paper from before the student joined is left out.
     */
    private CourseResults resultsFor(Course course, Student student, boolean releasedOnly, boolean withRank) {
        List<Paper> papers = paperRepository.findByCourseIdOrderByHeldOnAscIdAsc(course.getId()).stream()
                .filter(p -> !releasedOnly || p.isReleased())
                .toList();
        Map<Long, List<Mark>> marksByPaper = new HashMap<>();
        markRepository.findByPaperIds(papers.stream().map(Paper::getId).toList())
                .forEach(m -> marksByPaper.computeIfAbsent(m.getPaper().getId(), id -> new ArrayList<>()).add(m));
        Optional<Enrollment> enrollment = enrollmentRepository.findByStudentIdAndCourseId(student.getId(), course.getId());

        List<PaperResult> rows = new ArrayList<>();
        for (Paper paper : papers) {
            List<Mark> marks = marksByPaper.getOrDefault(paper.getId(), List.of());
            Mark own = marks.stream().filter(m -> m.getStudent().getId().equals(student.getId())).findFirst()
                    .orElse(null);
            boolean expected = enrollment.map(e -> e.isExpectedOn(paper.getHeldOn())).orElse(false);
            if (own == null && !expected) {
                continue;
            }
            List<BigDecimal> scores = marks.stream().map(Mark::getScore).toList();
            PaperStatistics stats = PaperStatistics.of(scores);
            BigDecimal score = own == null ? null : own.getScore();
            rows.add(new PaperResult(paper.getId(), paper.getTitle(), paper.getHeldOn(), paper.getMaxMarks(),
                    paper.isReleased(), score, PaperStatistics.percent(score, paper.getMaxMarks()),
                    stats.average(), PaperStatistics.percent(stats.average(), paper.getMaxMarks()),
                    withRank && score != null ? PaperStatistics.rank(score, scores) : null,
                    stats.sat(), own == null ? null : own.getFeedback()));
        }
        // Only APPROVED summaries: a draft is never shown outside the teacher's review page.
        List<Summary> summaries = aiDraftRepository.findByTypeAndStatusAndStudentIdAndCourseIdOrderByMonthDesc(
                        AiDraftType.PROGRESS_SUMMARY, AiDraftStatus.APPROVED, student.getId(), course.getId())
                .stream()
                .map(d -> new Summary(d.getMonth(), d.getContent(), d.getReviewedAt(), d.isDemoExample()))
                .toList();
        return new CourseResults(course.getId(), course.getName(), student.getId(), student.getFullName(), rows,
                summaries);
    }
}
