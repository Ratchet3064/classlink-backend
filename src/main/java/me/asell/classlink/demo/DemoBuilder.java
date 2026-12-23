package me.asell.classlink.demo;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import me.asell.classlink.ai.AiDraft;
import me.asell.classlink.ai.AiDraftRepository;
import me.asell.classlink.ai.AiDraftService;
import me.asell.classlink.ai.AiDraftType;
import me.asell.classlink.ai.AiFacts;
import me.asell.classlink.attendance.Attendance;
import me.asell.classlink.attendance.AttendanceMethod;
import me.asell.classlink.attendance.AttendanceRepository;
import me.asell.classlink.attendance.AttendanceStatus;
import me.asell.classlink.audit.AuditService;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.course.Course;
import me.asell.classlink.course.CourseRepository;
import me.asell.classlink.course.CourseSession;
import me.asell.classlink.course.CourseSessionRepository;
import me.asell.classlink.course.Hall;
import me.asell.classlink.course.HallRepository;
import me.asell.classlink.course.SessionGenerator;
import me.asell.classlink.course.SessionService;
import me.asell.classlink.course.SessionStatus;
import me.asell.classlink.course.dto.MoveSessionRequest;
import me.asell.classlink.demo.DemoPlan.ClassPlan;
import me.asell.classlink.exam.Mark;
import me.asell.classlink.exam.MarkRepository;
import me.asell.classlink.exam.Paper;
import me.asell.classlink.exam.PaperRepository;
import me.asell.classlink.fee.FeeInvoice;
import me.asell.classlink.fee.FeeInvoiceRepository;
import me.asell.classlink.fee.InvoiceService;
import me.asell.classlink.fee.OverdueFeeNotifier;
import me.asell.classlink.fee.Payment;
import me.asell.classlink.fee.PaymentMethod;
import me.asell.classlink.fee.PaymentRepository;
import me.asell.classlink.fee.PaymentService;
import me.asell.classlink.material.FileStorage;
import me.asell.classlink.material.Material;
import me.asell.classlink.material.MaterialRepository;
import me.asell.classlink.notification.NotificationService;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentCodeService;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.Role;
import me.asell.classlink.user.UserRepository;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns a {@link DemoPlan} into the rows of one demo institute, with weeks of history before today.
 * It uses the same entities and services as the app (no native SQL): sessions come from
 * SessionGenerator, cancelling, moving and waiving go through their services (so they are audited
 * and send notices), and overdue notices come from OverdueFeeNotifier.
 * Random choices use the plan's fixed seed, so every rebuild has the same people; only the dates move.
 */
@Service
public class DemoBuilder {

    /** How a student does: how often they come and how well they score (percent). */
    private enum Profile { REGULAR, AVERAGE, SLIPPING }

    /** A student being built, with what the history needs to know about them. */
    private record DemoStudent(int index, Student student, Profile profile, double level, int monthsOwed,
                               List<Enrollment> enrollments) {
    }

    /** One payment to make, before receipt numbers are given out in date order. */
    private record PlannedPayment(Student student, List<FeeInvoice> invoices, LocalDateTime at) {
    }

    private static final int SLIPPING_WEEKS = 5;

    private final InstituteService instituteService;
    private final UserRepository userRepository;
    private final HallRepository hallRepository;
    private final CourseRepository courseRepository;
    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final SessionGenerator sessionGenerator;
    private final CourseSessionRepository sessionRepository;
    private final AttendanceRepository attendanceRepository;
    private final FeeInvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final PaperRepository paperRepository;
    private final MarkRepository markRepository;
    private final MaterialRepository materialRepository;
    private final FileStorage fileStorage;
    private final SessionService sessionService;
    private final InvoiceService invoiceService;
    private final NotificationService notificationService;
    private final OverdueFeeNotifier overdueFeeNotifier;
    private final PasswordEncoder passwordEncoder;
    private final AiDraftService aiDraftService;
    private final AiDraftRepository aiDraftRepository;
    private final ObjectMapper objectMapper;

    public DemoBuilder(InstituteService instituteService, UserRepository userRepository,
                       HallRepository hallRepository, CourseRepository courseRepository,
                       StudentRepository studentRepository, EnrollmentRepository enrollmentRepository,
                       SessionGenerator sessionGenerator, CourseSessionRepository sessionRepository,
                       AttendanceRepository attendanceRepository, FeeInvoiceRepository invoiceRepository,
                       PaymentRepository paymentRepository, PaperRepository paperRepository,
                       MarkRepository markRepository, MaterialRepository materialRepository, FileStorage fileStorage,
                       SessionService sessionService, InvoiceService invoiceService,
                       NotificationService notificationService, OverdueFeeNotifier overdueFeeNotifier,
                       PasswordEncoder passwordEncoder, AiDraftService aiDraftService,
                       AiDraftRepository aiDraftRepository, ObjectMapper objectMapper) {
        this.aiDraftService = aiDraftService;
        this.aiDraftRepository = aiDraftRepository;
        this.objectMapper = objectMapper;
        this.instituteService = instituteService;
        this.userRepository = userRepository;
        this.hallRepository = hallRepository;
        this.courseRepository = courseRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.sessionGenerator = sessionGenerator;
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.paperRepository = paperRepository;
        this.markRepository = markRepository;
        this.materialRepository = materialRepository;
        this.fileStorage = fileStorage;
        this.sessionService = sessionService;
        this.invoiceService = invoiceService;
        this.notificationService = notificationService;
        this.overdueFeeNotifier = overdueFeeNotifier;
        this.passwordEncoder = passwordEncoder;
    }

    /** Builds the current (empty) institute from the plan. Runs inside DemoDataService's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void build(DemoPlan plan, LocalDateTime now) {
        Institute institute = instituteService.lockCurrent();
        Random random = new Random(plan.seed());
        LocalDate today = now.toLocalDate();
        LocalDate start = today.minusWeeks(plan.weeks());
        // One BCrypt hash for every demo account: hashing ~180 passwords one by one takes ~15 seconds.
        String hash = passwordEncoder.encode(DemoLogins.PASSWORD);

        String domain = plan.slug() + ".example";
        AppUser owner = user("owner@" + domain, hash, plan.ownerName(), Role.OWNER);
        AppUser office = plan.withOffice() ? user("office@" + domain, hash, "Nirmala Hettiarachchi", Role.STAFF) : owner;
        List<AppUser> teachers = new ArrayList<>();
        for (int i = 0; i < plan.teachers().size(); i++) {
            String email = (i == 0 ? "teacher" : "teacher" + (i + 1)) + "@" + domain;
            teachers.add(user(email, hash, plan.teachers().get(i), Role.TEACHER));
        }

        List<Course> courses = createClasses(plan, teachers);
        List<DemoStudent> students = createStudents(plan, institute, courses, hash, domain, random, start, today);

        // Sessions only ever come from SessionGenerator: run it "as of" every 4 weeks of the history, then
        // as of midnight today, so today keeps all its sessions even when the build runs in the evening.
        for (LocalDate t = start; t.isBefore(today); t = t.plusDays(SessionGenerator.DAYS_AHEAD)) {
            sessionGenerator.generate(t.atStartOfDay());
        }
        sessionGenerator.generate(today.atStartOfDay());

        Map<Long, Set<Long>> presentBySession = takeAttendance(students, office, today, random);
        createFees(students, office, owner, start, now, random);
        List<Paper> papers = createPapers(plan, courses, teachers, students, presentBySession, now, random);
        addMaterials(institute.getId(), plan, courses, teachers);
        if (plan.withOffice()) {
            aiExamples(courses.get(0), teachers.get(plan.classes().get(0).teacher()), students, now);
        }
        recentNotices(courses, students, papers, presentBySession, today);
        if (plan.withOffice()) {
            changeComingSessions(courses, office, today);
        }
        overdueFeeNotifier.notifyOverdue(now);
    }

    private AppUser user(String email, String hash, String fullName, Role role) {
        return userRepository.save(new AppUser(email, hash, fullName, role));
    }

    private List<Course> createClasses(DemoPlan plan, List<AppUser> teachers) {
        List<Hall> halls = plan.halls().stream().map(name -> hallRepository.save(new Hall(name, 40))).toList();
        List<Course> courses = new ArrayList<>();
        for (ClassPlan c : plan.classes()) {
            Course course = new Course(c.name(), c.subject(), c.grade(), teachers.get(c.teacher()),
                    halls.get(c.hall()), c.monthlyFee());
            course.replaceSchedule(c.timetable());
            courses.add(courseRepository.save(course));
        }
        return courses;
    }

    // ---- students, parents, enrolments ----

    private List<DemoStudent> createStudents(DemoPlan plan, Institute institute, List<Course> courses, String hash,
                                             String domain, Random random, LocalDate start, LocalDate today) {
        List<DemoStudent> students = new ArrayList<>();
        AppUser firstParent = null;
        String firstSurname = null;
        for (int i = 0; i < plan.studentGrades().size(); i++) {
            int grade = plan.studentGrades().get(i);
            // Student 2 is student 1's younger sibling: same surname, same parent login.
            String surname = i == 1 ? firstSurname : DemoNames.pick(DemoNames.SURNAMES, random);
            String fullName = DemoNames.pick(DemoNames.FIRST_NAMES, random) + " " + surname;
            String code = StudentCodeService.format(institute.getStudentCodePrefix(), institute.takeNextStudentNo());
            Student student = new Student(code, fullName, grade, null, DemoNames.pick(DemoNames.SCHOOLS, random), null);
            student.setUser(user(null, hash, fullName, Role.STUDENT));

            if (i == 0) {
                firstSurname = surname;
                firstParent = user("parent@" + domain, hash, DemoNames.pick(DemoNames.FIRST_NAMES, random) + " " + surname, Role.PARENT);
                student.setParent(firstParent);
            } else if (i == 1) {
                student.setParent(firstParent);
            } else if (i % 5 != 4) { // four in five students have a parent login
                student.setParent(user("parent" + (i + 1) + "@" + domain, hash,
                        DemoNames.pick(DemoNames.FIRST_NAMES, random) + " " + surname, Role.PARENT));
            }
            studentRepository.save(student);

            Profile profile = i % 19 == 7 ? Profile.SLIPPING : i % 4 == 3 ? Profile.AVERAGE : Profile.REGULAR;
            double level = switch (profile) {
                case REGULAR -> i == 0 ? 74 : 60 + random.nextInt(30);
                case AVERAGE -> 45 + random.nextInt(20);
                case SLIPPING -> 58 + random.nextInt(12);
            };
            int monthsOwed = i % 19 == 7 && i % 2 == 0 ? 2 : i % 23 == 11 ? 1 : 0;

            // Most joined when the history starts; a few joined 6 weeks ago.
            LocalDate joined = i % 13 == 12 && plan.weeks() > 8 ? today.minusWeeks(6) : start.minusDays(random.nextInt(7));
            List<Enrollment> enrollments = new ArrayList<>();
            for (Course course : courses) {
                if (course.getGrade() == grade) {
                    enrollments.add(enrollmentRepository.save(new Enrollment(student, course, joined)));
                }
            }
            if (i == 15 && enrollments.size() > 1) { // one student stopped coming to one of their classes
                enrollments.get(1).leave(today.minusWeeks(3));
            }
            students.add(new DemoStudent(i, student, profile, level, monthsOwed, enrollments));
        }
        return students;
    }

    private static double attendanceChance(DemoStudent s, LocalDate date, LocalDate today) {
        return switch (s.profile()) {
            case REGULAR -> 0.94;
            case AVERAGE -> 0.8;
            case SLIPPING -> date.isBefore(today.minusWeeks(SLIPPING_WEEKS)) ? 0.9 : 0.35;
        };
    }

    private static double level(DemoStudent s, LocalDate date, LocalDate today) {
        boolean slipped = s.profile() == Profile.SLIPPING && !date.isBefore(today.minusWeeks(SLIPPING_WEEKS));
        return slipped ? s.level() - 30 : s.level();
    }

    // ---- attendance: every session before today is closed ----

    private Map<Long, Set<Long>> takeAttendance(List<DemoStudent> students, AppUser door, LocalDate today,
                                                Random random) {
        Map<Long, List<DemoStudent>> byCourse = byCourse(students);
        Map<Long, Set<Long>> present = new HashMap<>();
        for (CourseSession session : sessionsInOrder()) {
            if (!session.getDate().isBefore(today) || session.getStatus() != SessionStatus.SCHEDULED) {
                continue;
            }
            Set<Long> here = new HashSet<>();
            for (DemoStudent s : byCourse.getOrDefault(session.getCourse().getId(), List.of())) {
                if (!enrollmentIn(s, session.getCourse()).isExpectedOn(session.getDate())) {
                    continue;
                }
                Attendance attendance = new Attendance(session, s.student());
                if (random.nextDouble() < attendanceChance(s, session.getDate(), today)) {
                    LocalDateTime arrived = session.getDate().atTime(session.getStartTime()).minusMinutes(random.nextInt(15));
                    attendance.mark(AttendanceStatus.PRESENT, AttendanceMethod.DOOR, arrived, door.getId());
                    here.add(s.student().getId());
                } else {
                    attendance.mark(AttendanceStatus.ABSENT, AttendanceMethod.AUTO,
                            session.getDate().atTime(session.getEndTime()), null);
                }
                attendanceRepository.save(attendance);
            }
            session.close();
            present.put(session.getId(), here);
        }
        return present;
    }

    // ---- fees: invoices for every month of the history, most of them paid ----

    private void createFees(List<DemoStudent> students, AppUser cashier, AppUser owner, LocalDate start,
                            LocalDateTime now, Random random) {
        LocalDate today = now.toLocalDate();
        YearMonth first = YearMonth.from(start);
        YearMonth current = YearMonth.from(today);
        List<PlannedPayment> payments = new ArrayList<>();
        FeeInvoice toWaive = null;
        LocalDateTime waivedAt = null;

        for (DemoStudent s : students) {
            for (YearMonth month = first; !month.isAfter(current); month = month.plusMonths(1)) {
                List<FeeInvoice> invoices = new ArrayList<>();
                LocalDate joined = null;
                for (Enrollment e : s.enrollments()) {
                    boolean inMonth = !e.getEnrolledOn().isAfter(month.atEndOfMonth())
                            && (e.getLeftOn() == null || !e.getLeftOn().isBefore(month.atDay(1)));
                    if (inMonth) {
                        LocalDate from = e.getEnrolledOn().isAfter(month.atDay(1)) ? e.getEnrolledOn() : month.atDay(1);
                        invoices.add(invoiceRepository.save(
                                new FeeInvoice(s.student(), e.getCourse(), month, from.atTime(0, 15))));
                        joined = joined == null || from.isAfter(joined) ? from : joined;
                    }
                }
                if (invoices.isEmpty()) {
                    continue;
                }
                if (s.index() == 4 && month.equals(first)) { // a scholarship: the first month is waived
                    toWaive = invoices.get(0);
                    waivedAt = joined.plusDays(2).atTime(10, 20); // the owner decided it in the first week
                    continue;
                }
                long monthsBack = ChronoUnit.MONTHS.between(month, current);
                boolean owes = monthsBack == 0 ? s.monthsOwed() > 0 : monthsBack <= s.monthsOwed();
                // This month: by the 10th most families have paid; early in the month fewer.
                boolean paysThisMonth = monthsBack > 0 || random.nextDouble() < (today.getDayOfMonth() > 10 ? 0.85 : 0.4);
                LocalDate payDay = month.atDay(1 + random.nextInt(10));
                if (payDay.isBefore(joined)) {
                    payDay = joined;
                }
                if (!owes && paysThisMonth && payDay.isBefore(today)) {
                    payments.add(new PlannedPayment(s.student(), invoices,
                            payDay.atTime(9 + random.nextInt(9), random.nextInt(60))));
                }
            }
        }

        // Receipt numbers go up with the date, like at a real counter.
        payments.sort(Comparator.comparing(PlannedPayment::at));
        Institute institute = instituteService.lockCurrent();
        for (PlannedPayment p : payments) {
            BigDecimal total = p.invoices().stream().map(FeeInvoice::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            PaymentMethod method = random.nextDouble() < 0.8 ? PaymentMethod.CASH : PaymentMethod.BANK_TRANSFER;
            Payment payment = paymentRepository.save(new Payment(
                    PaymentService.formatReceiptNo(institute.takeNextReceiptNo()), p.student(), total, method, p.at(), cashier));
            p.invoices().forEach(invoice -> invoice.markPaid(payment));
        }
        if (toWaive != null) {
            Long id = toWaive.getId();
            LocalDateTime at = waivedAt;
            AuditService.replayAt(at,
                    () -> actingAs(owner, () -> invoiceService.waive(id, "Scholarship: first month free")));
        }
    }

    // ---- papers: one every two weeks per class, marks for the students who were there ----

    private List<Paper> createPapers(DemoPlan plan, List<Course> courses, List<AppUser> teachers,
                                     List<DemoStudent> students, Map<Long, Set<Long>> presentBySession,
                                     LocalDateTime now, Random random) {
        LocalDate today = now.toLocalDate();
        Map<Long, List<DemoStudent>> byCourse = byCourse(students);
        List<CourseSession> sessions = sessionsInOrder();
        List<Paper> papers = new ArrayList<>();
        for (int c = 0; c < courses.size(); c++) {
            Course course = courses.get(c);
            ClassPlan classPlan = plan.classes().get(c);
            AppUser teacher = teachers.get(classPlan.teacher());
            int number = 0;
            for (int weeksAgo = plan.weeks() - 1; weeksAgo >= 1; weeksAgo -= 2) {
                LocalDate from = today.minusWeeks(weeksAgo);
                CourseSession held = sessions.stream()
                        .filter(s -> s.getCourse().getId().equals(course.getId()) && s.getStatus() == SessionStatus.CLOSED
                                && !s.getDate().isBefore(from) && s.getDate().isBefore(from.plusWeeks(1)))
                        .findFirst().orElse(null);
                if (held == null) {
                    continue;
                }
                // Each topic once; with a long history the topics come round again as revision papers.
                List<String> topics = classPlan.topics();
                String topic = topics.get(number % topics.size());
                String title = number < topics.size() ? topic + " paper" : "Revision: " + topic;
                int maxMarks = number % 3 == 2 ? 50 : 100;
                Paper paper = paperRepository.save(new Paper(course, title, held.getDate(), maxMarks, teacher.getId()));
                number++;

                Set<Long> present = presentBySession.getOrDefault(held.getId(), Set.of());
                for (DemoStudent s : byCourse.getOrDefault(course.getId(), List.of())) {
                    if (!present.contains(s.student().getId())) {
                        continue; // no mark row = absent
                    }
                    double percent = Math.max(5, Math.min(98, level(s, held.getDate(), today) + random.nextGaussian() * 8));
                    long score = Math.round(percent * maxMarks / 100);
                    Mark mark = new Mark(paper, s.student());
                    mark.set(BigDecimal.valueOf(score), random.nextDouble() < 0.35 ? feedback(percent, random) : null);
                    markRepository.save(mark);
                }
                // Released two days later; the newest paper may still be waiting (the teacher can release it live).
                LocalDateTime releaseAt = held.getDate().plusDays(2).atTime(18, 0);
                if (releaseAt.isBefore(now)) {
                    paper.release(releaseAt);
                }
                papers.add(paper);
            }
        }
        return papers;
    }

    private static String feedback(double percent, Random random) {
        if (percent >= 75) {
            return DemoNames.pick(DemoNames.FEEDBACK_GOOD, random);
        }
        return DemoNames.pick(percent >= 50 ? DemoNames.FEEDBACK_MIDDLE : DemoNames.FEEDBACK_WEAK, random);
    }

    // ---- AI examples: pre-written, marked demo_example, already approved by the teacher ----

    /**
     * Last month's progress summaries for the first few students of the first class (the demo student
     * VA-00001 among them), and one paper draft, so the AI pages aren't empty. They are written from a
     * template, not by the AI, carry the demo_example flag (shown as "Demo example") and don't count
     * towards the daily AI limit. Approved by the class's teacher, like any summary a parent sees.
     */
    private void aiExamples(Course course, AppUser teacher, List<DemoStudent> students, LocalDateTime now) {
        YearMonth month = YearMonth.from(now).minusMonths(1);
        LocalDateTime approvedAt = month.plusMonths(1).atDay(3).atTime(19, 0);
        if (approvedAt.isAfter(now)) {
            approvedAt = now;
        }
        List<DemoStudent> inCourse = byCourse(students).getOrDefault(course.getId(), List.of());
        int written = 0;
        for (DemoStudent s : inCourse) {
            if (written == 3) {
                break;
            }
            Map<String, Object> facts;
            try {
                facts = aiDraftService.summaryFacts(course, s.student(), month);
            } catch (ConflictException nothingThatMonth) {
                continue; // e.g. a student who joined later
            }
            AiDraft draft = new AiDraft(AiDraftType.PROGRESS_SUMMARY, course, s.student(), null, month,
                    "Progress summary, " + month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " "
                            + month.getYear(),
                    AiFacts.json(objectMapper, facts), DemoTexts.progressSummary(facts), teacher.getId(),
                    approvedAt);
            approveExample(draft, teacher, approvedAt);
            notificationService.progressSummary(s.student(), course, month);
            written++;
        }

        Map<String, Object> paperFacts = new LinkedHashMap<>();
        paperFacts.put("subject", course.getSubject());
        paperFacts.put("grade", course.getGrade());
        paperFacts.put("examLevel", AiFacts.examLevel(course.getGrade()));
        paperFacts.put("topic", DemoTexts.PAPER_TOPIC);
        paperFacts.put("questions", DemoTexts.PAPER_QUESTIONS);
        paperFacts.put("maxMarks", DemoTexts.PAPER_MAX_MARKS);
        paperFacts.put("teacherNotes", null);
        approveExample(new AiDraft(AiDraftType.PAPER, course, null, null, null, DemoTexts.PAPER_TOPIC,
                AiFacts.json(objectMapper, paperFacts), DemoTexts.PAPER, teacher.getId(), approvedAt), teacher,
                approvedAt);
    }

    private void approveExample(AiDraft draft, AppUser teacher, LocalDateTime approvedAt) {
        draft.markAsDemoExample();
        draft.approve(draft.getContent(), teacher.getId(), approvedAt);
        aiDraftRepository.save(draft);
    }

    // ---- materials: two small PDFs ----

    private void addMaterials(Long instituteId, DemoPlan plan, List<Course> courses, List<AppUser> teachers) {
        addMaterial(instituteId, courses.get(0), teachers.get(plan.classes().get(0).teacher()),
                "Formula sheet", "formula-sheet.pdf");
        Course last = courses.get(courses.size() - 1);
        addMaterial(instituteId, last, teachers.get(plan.classes().get(courses.size() - 1).teacher()),
                "Revision plan for the term", "revision-plan.pdf");
    }

    private void addMaterial(Long instituteId, Course course, AppUser teacher, String title, String fileName) {
        ClassPathResource file = new ClassPathResource("demo/" + fileName);
        String key = UUID.randomUUID().toString();
        try (InputStream in = file.getInputStream()) {
            fileStorage.save(instituteId, key, in);
            materialRepository.save(new Material(course, title, fileName, "application/pdf", file.contentLength(),
                    key, teacher.getId()));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the demo file " + fileName, e);
        }
    }

    // ---- notices and changes, so the bell and the audit log have something recent ----

    private void recentNotices(List<Course> courses, List<DemoStudent> students, List<Paper> papers,
                               Map<Long, Set<Long>> presentBySession, LocalDate today) {
        Map<Long, List<DemoStudent>> byCourse = byCourse(students);
        List<CourseSession> sessions = sessionsInOrder();
        for (Course course : courses) {
            List<DemoStudent> inCourse = byCourse.getOrDefault(course.getId(), List.of());
            // Absence notices from the class's latest closed session.
            sessions.stream()
                    .filter(s -> s.getCourse().getId().equals(course.getId()) && s.getStatus() == SessionStatus.CLOSED)
                    .reduce((a, b) -> b)
                    .ifPresent(last -> inCourse.stream()
                            .filter(s -> enrollmentIn(s, course).isExpectedOn(last.getDate()))
                            .filter(s -> !presentBySession.getOrDefault(last.getId(), Set.of()).contains(s.student().getId()))
                            .forEach(s -> notificationService.absent(s.student(), last)));
            // A results notice for the class's latest released paper.
            papers.stream()
                    .filter(p -> p.getCourse().getId().equals(course.getId()) && p.getReleasedAt() != null)
                    .reduce((a, b) -> b)
                    .ifPresent(p -> notificationService.resultsReleased(p,
                            inCourse.stream().filter(s -> enrollmentIn(s, course).isExpectedOn(today))
                                    .map(DemoStudent::student).toList()));
        }
    }

    /** The office cancels one session and moves another in the coming week (audited, with notices). */
    private void changeComingSessions(List<Course> courses, AppUser office, LocalDate today) {
        List<CourseSession> sessions = sessionsInOrder();
        CourseSession toCancel = nextSession(sessions, courses.get(2), today.plusDays(2));
        CourseSession toMove = nextSession(sessions, courses.get(courses.size() - 2), today.plusDays(2));
        // Decided yesterday afternoon, so the audit log doesn't show the night's build time.
        AuditService.replayAt(today.minusDays(1).atTime(16, 30), () -> actingAs(office, () -> {
            CurrentUser actor = currentUser(office);
            if (toCancel != null) {
                sessionService.cancel(actor, toCancel.getId(), "The teacher is at an exam marking camp");
            }
            if (toMove != null) {
                sessionService.move(actor, toMove.getId(), new MoveSessionRequest(toMove.getDate().plusDays(1),
                        toMove.getStartTime(), toMove.getEndTime(), toMove.getHall() == null ? null : toMove.getHall().getId(),
                        "The hall is booked for a parents' meeting"));
            }
        }));
    }

    private static CourseSession nextSession(List<CourseSession> sessions, Course course, LocalDate from) {
        return sessions.stream()
                .filter(s -> s.getCourse().getId().equals(course.getId()) && s.getStatus() == SessionStatus.SCHEDULED
                        && !s.getDate().isBefore(from))
                .findFirst().orElse(null);
    }

    // ---- helpers ----

    private List<CourseSession> sessionsInOrder() {
        List<CourseSession> sessions = new ArrayList<>(sessionRepository.findAll());
        sessions.sort(Comparator.comparing(CourseSession::getDate).thenComparing(CourseSession::getStartTime));
        return sessions;
    }

    private static Map<Long, List<DemoStudent>> byCourse(List<DemoStudent> students) {
        Map<Long, List<DemoStudent>> byCourse = new HashMap<>();
        for (DemoStudent s : students) {
            for (Enrollment e : s.enrollments()) {
                byCourse.computeIfAbsent(e.getCourse().getId(), k -> new ArrayList<>()).add(s);
            }
        }
        return byCourse;
    }

    private static Enrollment enrollmentIn(DemoStudent s, Course course) {
        return s.enrollments().stream().filter(e -> e.getCourse().getId().equals(course.getId())).findFirst()
                .orElseThrow();
    }

    private static CurrentUser currentUser(AppUser user) {
        return new CurrentUser(user.getId(), user.getInstituteId(), user.getRole(), user.getFullName());
    }

    /**
     * Runs a service call as if this demo user made it, so the audit log names them (AuditService takes
     * the actor from the security context). Only used here, by the demo builder.
     */
    private static void actingAs(AppUser user, Runnable action) {
        CurrentUser principal = currentUser(user);
        var authorities = List.of(new SimpleGrantedAuthority(user.getRole().authority()));
        var previous = SecurityContextHolder.getContext().getAuthentication();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities));
        try {
            action.run();
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }
}
