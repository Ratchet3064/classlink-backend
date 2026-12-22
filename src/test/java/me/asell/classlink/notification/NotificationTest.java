package me.asell.classlink.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.asell.classlink.course.CourseSession;
import me.asell.classlink.course.CourseSessionRepository;
import me.asell.classlink.fee.OverdueFeeNotifier;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** Who is told what, when: absences, corrections, cancelled and moved sessions, overdue fees. */
@ExtendWith(OutputCaptureExtension.class) // to read LogEmailSender's line
class NotificationTest extends IntegrationTest {

    @Autowired
    Clock clock;

    @Autowired
    OverdueFeeNotifier overdueFeeNotifier;

    @Autowired
    NotificationService notificationService;

    @Autowired
    NotificationRepository notificationRepository;

    @Autowired
    StudentRepository studentRepository;

    @Autowired
    CourseSessionRepository sessionRepository;

    @Autowired
    TransactionTemplate transaction;

    String slug;
    Institute institute;
    Cookie staff;
    Long course; // held every day, so there is a session today and tomorrow

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("note");
        institute = createInstitute(slug);
        createUser(institute, Role.STAFF, "staff@x.lk");
        staff = login(slug, "staff@x.lk", PASSWORD);
        course = createDailyCourse(slug, staff, "Physics", createUser(institute, Role.TEACHER, "teacher@x.lk"));
    }

    @Test
    void closingTellsTheParentsOfAbsentStudentsOnly(CapturedOutput output) throws Exception {
        Long parentOfPresent = createUser(institute, Role.PARENT, "p1@x.lk");
        Long parentOfAbsent = createUser(institute, Role.PARENT, "p2@x.lk");
        enrolled("Kasun", parentOfPresent, true); // TS-00001
        enrolled("Nimal", parentOfAbsent, true); // TS-00002
        enrolled("No Parent", null, false);
        Long session = today();
        scan(slug, staff, session, "TS-00001").andExpect(status().isOk());

        close(session).andExpect(status().isOk());

        assertThat(notices("p1@x.lk")).isEmpty();
        assertThat(notices("p2@x.lk")).singleElement().satisfies(n -> {
            assertThat(n.get("type")).isEqualTo("ABSENT");
            assertThat((String) n.get("body")).contains("Nimal was marked absent from Physics");
        });
        assertThat(allNotifications()).hasSize(1); // not the students, nobody for "No Parent"
        assertThat(output).contains("Email to user " + parentOfAbsent + " ");
        assertThat(output).doesNotContain("Email to user " + parentOfPresent + " ");
    }

    @Test
    void correctionsAfterClosingAreSentButMarksBeforeClosingAreNot() throws Exception {
        Long kasun = enrolled("Kasun", createUser(institute, Role.PARENT, "p1@x.lk"), false);
        Long nimal = enrolled("Nimal", createUser(institute, Role.PARENT, "p2@x.lk"), false);
        Long session = today();
        mark(session, kasun, "ABSENT").andExpect(status().isOk());
        mark(session, kasun, "PRESENT").andExpect(status().isOk());
        assertThat(allNotifications()).isEmpty(); // still open: nothing is sent yet

        close(session).andExpect(status().isOk()); // Kasun present, Nimal absent
        mark(session, nimal, "PRESENT").andExpect(status().isOk());
        mark(session, kasun, "ABSENT").andExpect(status().isOk());

        assertThat(notices("p2@x.lk")).extracting(n -> n.get("type"))
                .containsExactly("ABSENCE_CORRECTED", "ABSENT"); // newest first
        assertThat((String) notices("p2@x.lk").get(0).get("body")).contains("Nimal was present at Physics");
        assertThat(notices("p1@x.lk")).extracting(n -> n.get("type")).containsExactly("ABSENT");
    }

    @Test
    void cancelAndMoveTellEveryExpectedStudentAndParentOnce() throws Exception {
        Long parent = createUser(institute, Role.PARENT, "p1@x.lk");
        enrolled("Kasun", parent, true); // TS-00001
        enrolled("Dilini", parent, true); // TS-00002, Kasun's sister
        Long leaver = enrolled("Leaver", createUser(institute, Role.PARENT, "p2@x.lk"), false);
        putAs(slug, staff, "/api/enrollments/" + enrollmentOf(leaver) + "/leave", null).andExpect(status().isOk());

        Long tomorrow = sessionOn(slug, staff, course, LocalDate.now(clock).plusDays(1));
        putAs(slug, staff, "/api/sessions/" + tomorrow + "/cancel", Map.of("reason", "The teacher is ill"))
                .andExpect(status().isOk());

        assertThat(notices("p1@x.lk")).singleElement().satisfies(n -> {
            assertThat(n.get("type")).isEqualTo("SESSION_CANCELLED");
            assertThat((String) n.get("body")).startsWith("Kasun and Dilini's class Physics on ")
                    .endsWith("is cancelled. Reason: The teacher is ill");
        });
        assertThat(notices("TS-00001")).singleElement()
                .satisfies(n -> assertThat((String) n.get("body")).startsWith("Your class Physics"));
        assertThat(notices("p2@x.lk")).isEmpty(); // left the class

        // A refused move tells nobody.
        // At least 2 days ahead, so it is not tomorrow's session that was just cancelled.
        LocalDate saturday = LocalDate.now(clock).plusDays(2).with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
        Long hall = createHall(slug, staff, "Hall A");
        createCourse(slug, staff, "Chemistry", createUser(institute, Role.TEACHER, "t2@x.lk"), hall); // Sat 08-10
        Long session = sessionOn(slug, staff, course, saturday);
        move(session, saturday, hall).andExpect(status().isConflict());
        assertThat(notices("TS-00002")).hasSize(1);

        move(session, saturday, null).andExpect(status().isOk());
        assertThat(notices("TS-00002")).first().satisfies(n -> {
            assertThat(n.get("type")).isEqualTo("SESSION_MOVED");
            assertThat((String) n.get("body")).contains("at 00:00 has moved to").contains("08:00–09:00. Reason: Exam");
        });
        assertThat(notices("p1@x.lk")).hasSize(2);
    }

    @Test
    void overdueFeesAreToldOnceToTheStudentAndTheParent() throws Exception {
        enrolled("Owes", createUser(institute, Role.PARENT, "p1@x.lk"), true); // TS-00001
        Long payer = enrolled("Pays", createUser(institute, Role.PARENT, "p2@x.lk"), true);
        Long waived = enrolled("Waived", createUser(institute, Role.PARENT, "p3@x.lk"), true);
        payInvoices(slug, staff, payer, invoiceIds(slug, staff, payer)).andExpect(status().isCreated());
        putAs(slug, staff, "/api/invoices/" + invoiceIds(slug, staff, waived).get(0) + "/waive",
                Map.of("reason", "Scholarship")).andExpect(status().isOk());
        LocalDateTime now = LocalDateTime.now(clock);

        // Invoiced today: within the grace period, so not overdue yet.
        assertThat(notifyOverdue(now)).isZero();
        assertThat(notifyOverdue(now.plusDays(40))).isEqualTo(1);
        assertThat(notifyOverdue(now.plusDays(41))).isZero(); // told once only

        for (String login : List.of("p1@x.lk", "TS-00001")) {
            assertThat(notices(login)).singleElement().satisfies(n -> {
                assertThat(n.get("type")).isEqualTo("FEES_OVERDUE");
                assertThat(n.get("title")).isEqualTo("Fees overdue for Owes");
                assertThat((String) n.get("body")).contains("Physics, ").contains(": LKR 2,500.00.");
            });
        }
        assertThat(allNotifications()).hasSize(2);
    }

    @Test
    void everyoneReadsAndMarksOnlyTheirOwn() throws Exception {
        enrolled("Kasun", createUser(institute, Role.PARENT, "p1@x.lk"), false);
        enrolled("Nimal", createUser(institute, Role.PARENT, "p2@x.lk"), false);
        close(today()).andExpect(status().isOk());
        Cookie p1 = login(slug, "p1@x.lk", PASSWORD);
        Cookie p2 = login(slug, "p2@x.lk", PASSWORD);
        Number p2Notice = (Number) notices("p2@x.lk").get(0).get("id");

        putAs(slug, p1, "/api/notifications/" + p2Notice + "/read", null).andExpect(status().isNotFound());
        getAs(slug, p2, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(1));
        putAs(slug, p2, "/api/notifications/" + p2Notice + "/read", null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true));
        getAs(slug, p2, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(0));

        getAs(slug, p1, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(1));
        putAs(slug, p1, "/api/notifications/read-all", null).andExpect(status().isNoContent());
        getAs(slug, p1, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(0));
        getAs(slug, null, "/api/notifications/unread-count").andExpect(status().isUnauthorized());
    }

    @Test
    void aRolledBackChangeLeavesNoNoticeAndSendsNoEmail(CapturedOutput output) throws Exception {
        Long parent = createUser(institute, Role.PARENT, "p1@x.lk");
        Long kasun = enrolled("Kasun", parent, false);
        Long session = today();

        TenantContext.runAs(institute.getId(), () -> transaction.execute(tx -> {
            Student student = studentRepository.findById(kasun).orElseThrow();
            CourseSession courseSession = sessionRepository.findById(session).orElseThrow();
            notificationService.absent(student, courseSession);
            tx.setRollbackOnly(); // as if something after it failed
            return null;
        }));

        assertThat(allNotifications()).isEmpty();
        assertThat(output).doesNotContain("Email to user " + parent + " ");
    }

    // ---- Helpers ----

    /** A student in the Physics class, with an optional parent and an optional own login. */
    private Long enrolled(String name, Long parentId, boolean withLogin) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("student", studentDetails(name)));
        if (parentId != null) {
            body.put("parent", Map.of("existingParentId", parentId));
        }
        if (withLogin) {
            body.put("login", Map.of("password", PASSWORD));
        }
        Long student = idFrom(registerStudent(slug, staff, body), "$.id");
        enrollStudent(slug, staff, student, course);
        return student;
    }

    private Long enrollmentOf(Long student) throws Exception {
        String json = getAs(slug, staff, "/api/students/" + student).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.enrollments[0].id")).longValue();
    }

    private Long today() throws Exception {
        return sessionOn(slug, staff, course, LocalDate.now(clock));
    }

    private ResultActions close(Long session) throws Exception {
        return putAs(slug, staff, "/api/sessions/" + session + "/close", null);
    }

    private ResultActions mark(Long session, Long student, String value)
            throws Exception {
        return putAs(slug, staff, "/api/sessions/" + session + "/attendance/" + student, Map.of("status", value));
    }

    private ResultActions move(Long session, LocalDate date, Long hall)
            throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("date", date.toString(), "startTime", "08:00",
                "endTime", "09:00", "reason", "Exam"));
        body.put("hallId", hall);
        return putAs(slug, staff, "/api/sessions/" + session + "/move", body);
    }

    private int notifyOverdue(LocalDateTime now) {
        return TenantContext.runAs(institute.getId(), () -> overdueFeeNotifier.notifyOverdue(now));
    }

    /** The user's notifications as JSON objects, newest first. Logs in with an email or a student code. */
    private List<Map<String, Object>> notices(String loginName) throws Exception {
        String json = getAs(slug, login(slug, loginName, PASSWORD), "/api/notifications")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.items");
    }

    private List<Notification> allNotifications() {
        return TenantContext.runAs(institute.getId(), notificationRepository::findAll);
    }
}
