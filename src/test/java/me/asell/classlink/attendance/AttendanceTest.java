package me.asell.classlink.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import me.asell.classlink.attendance.dto.ScanResponse.ScanResult;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.fee.FeeInvoiceRepository;
import me.asell.classlink.fee.FeeStatus;
import me.asell.classlink.fee.InvoiceService;
import me.asell.classlink.audit.AuditService;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** The door screen, marking by hand, closing a session, and who may see attendance. */
class AttendanceTest extends IntegrationTest {

    @Autowired
    Clock clock;

    @Autowired
    AttendanceService attendanceService;

    String slug;
    Institute institute;
    Cookie staff;
    Long staffId;
    Cookie teacher;
    Long physics;
    Long session; // today's session of Physics

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("att");
        institute = createInstitute(slug);
        staffId = createUser(institute, Role.STAFF, "staff@x.lk");
        staff = login(slug, "staff@x.lk", PASSWORD);
        Long teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
        teacher = login(slug, "teacher@x.lk", PASSWORD);
        physics = createDailyCourse(slug, staff, "Physics", teacherId);
        session = sessionOn(slug, staff, physics, today());
    }

    // ---- The door ----

    @Test
    void scanningMarksAnEnrolledStudentOnce() throws Exception {
        student("Kasun", true); // TS-00001
        scan(slug, staff, session, " ts-00001 ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("MARKED"))
                .andExpect(jsonPath("$.studentName").value("Kasun"))
                .andExpect(jsonPath("$.markedAt").exists());
        scan(slug, staff, session, "TS-00001")
                .andExpect(jsonPath("$.result").value("ALREADY_MARKED"))
                .andExpect(jsonPath("$.markedAt").exists());
        getAs(slug, staff, "/api/sessions")
                .andExpect(jsonPath("$[0].present").value(1))
                .andExpect(jsonPath("$[0].expected").value(1));
    }

    @Test
    void aWrongCardIsShownButNothingIsSaved() throws Exception {
        student("Visitor", false); // TS-00001
        scan(slug, staff, session, "TS-00001")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("NOT_ENROLLED"))
                .andExpect(jsonPath("$.studentName").value("Visitor"));
        scan(slug, staff, session, "XX-99999").andExpect(jsonPath("$.result").value("UNKNOWN_CODE"));
        roster().andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void onlyTodaysOpenSessionCanBeScanned() throws Exception {
        student("Kasun", true);
        Long tomorrow = sessionOn(slug, staff, physics, today().plusDays(1));
        Long later = sessionOn(slug, staff, physics, today().plusDays(2));
        putAs(slug, staff, "/api/sessions/" + later + "/cancel", Map.of("reason", "x")).andExpect(status().isOk());

        scan(slug, staff, tomorrow, "TS-00001").andExpect(status().isConflict());
        scan(slug, staff, later, "TS-00001").andExpect(status().isConflict());
        close(tomorrow).andExpect(status().isConflict());
        close(session).andExpect(status().isOk());
        scan(slug, staff, session, "TS-00001").andExpect(status().isConflict());
    }

    @Test
    void theDoorWarnsAboutUnpaidFeesButTeachersDoNotSeeThat() throws Exception {
        Long paid = student("Paid", true); // TS-00001
        student("Owes", true); // TS-00002
        payInvoices(slug, staff, paid, invoiceIds(slug, staff, paid)).andExpect(status().isCreated());

        scan(slug, staff, session, "TS-00001").andExpect(jsonPath("$.feeStatus").value("NONE"));
        // Invoiced today, so within the 7 days of grace: unpaid, but never overdue yet.
        scan(slug, staff, session, "TS-00002")
                .andExpect(jsonPath("$.result").value("MARKED"))
                .andExpect(jsonPath("$.feeStatus").value("UNPAID"));
        scan(slug, teacher, session, "TS-00002")
                .andExpect(jsonPath("$.result").value("ALREADY_MARKED"))
                .andExpect(jsonPath("$.feeStatus").doesNotExist());
    }

    @Test
    void theFeeWarningBecomesOverdueAfterTheGracePeriod(@Autowired FeeInvoiceRepository invoices,
            @Autowired StudentRepository students, @Autowired AuditService audit,
            @Autowired TransactionTemplate transaction) throws Exception {
        Long student = student("Owes", true);
        Clock nextMonth = Clock.fixed(today().plusDays(40).atTime(9, 0).atZone(clock.getZone()).toInstant(),
                clock.getZone());
        InvoiceService later = new InvoiceService(invoices, students, instituteService, audit, nextMonth);
        FeeStatus status = TenantContext.runAs(institute.getId(),
                () -> transaction.execute(tx -> later.feeStatus(student)));
        assertThat(status).isEqualTo(FeeStatus.OVERDUE);
    }

    @Test
    void twoDoorScreensMarkAStudentOnlyOnce() throws Exception {
        student("Kasun", true);
        CurrentUser actor = new CurrentUser(staffId, institute.getId(), Role.STAFF, "Staff");
        Callable<ScanResult> scanOnce = () -> TenantContext.runAs(institute.getId(),
                () -> attendanceService.scan(actor, session, "TS-00001").result());
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<ScanResult> results = new ArrayList<>();
            for (Future<ScanResult> f : pool.invokeAll(Collections.nCopies(4, scanOnce))) {
                results.add(f.get());
            }
            assertThat(results).containsExactlyInAnyOrder(ScanResult.MARKED, ScanResult.ALREADY_MARKED,
                    ScanResult.ALREADY_MARKED, ScanResult.ALREADY_MARKED);
        } finally {
            pool.shutdown();
        }
        roster().andExpect(jsonPath("$.length()").value(1));
    }

    // ---- Closing and correcting ----

    @Test
    void closingMarksOnlyTheMissingStudentsAbsent() throws Exception {
        student("Anil", true); // TS-00001, comes
        student("Bimal", true); // TS-00002, doesn't
        Long left = student("Chamara", false);
        Long enrollment = enrollStudent(slug, staff, left, physics);
        putAs(slug, staff, "/api/enrollments/" + enrollment + "/leave", null).andExpect(status().isOk());
        Long inactive = student("Dinesh", true);
        putAs(slug, staff, "/api/students/" + inactive + "/active", Map.of("active", false));
        scan(slug, staff, session, "TS-00001");

        roster().andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].studentName").value("Bimal"))
                .andExpect(jsonPath("$[1].status").doesNotExist());
        close(session).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.present").value(1))
                .andExpect(jsonPath("$.expected").value(2));
        close(session).andExpect(status().isConflict());

        // Someone who joins afterwards is not on the closed list.
        student("Eranga", true);
        roster().andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].method").value("DOOR"))
                .andExpect(jsonPath("$[1].status").value("ABSENT"))
                .andExpect(jsonPath("$[1].method").value("AUTO"));
    }

    @Test
    void correctionsAreAuditedOnlyAfterClosing() throws Exception {
        Long kasun = student("Kasun", true);
        Long visitor = student("Visitor", false);
        mark(staff, kasun, "PRESENT").andExpect(status().isOk()).andExpect(jsonPath("$.method").value("MANUAL"));
        mark(staff, kasun, "ABSENT").andExpect(jsonPath("$.status").value("ABSENT"));
        mark(staff, visitor, "PRESENT").andExpect(status().isNotFound());
        scan(slug, staff, session, "TS-00001").andExpect(jsonPath("$.result").value("MARKED")); // came after all
        close(session);

        Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
        getAs(slug, owner, "/api/audit-log").andExpect(jsonPath("$.totalItems").value(0));
        mark(teacher, kasun, "ABSENT").andExpect(status().isOk());
        mark(teacher, kasun, "ABSENT").andExpect(status().isOk()); // no change, no second entry
        getAs(slug, owner, "/api/audit-log")
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].action").value("ATTENDANCE_CHANGED"))
                .andExpect(jsonPath("$.items[0].oldValue", containsString("PRESENT")))
                .andExpect(jsonPath("$.items[0].newValue", containsString("TS-00001")));
    }

    @Test
    void aMarkedSessionCannotBeCancelledOrMoved() throws Exception {
        student("Kasun", true);
        scan(slug, staff, session, "TS-00001");
        putAs(slug, staff, "/api/sessions/" + session + "/cancel", Map.of("reason", "x"))
                .andExpect(status().isConflict());
    }

    // ---- Who may see what ----

    @Test
    void teachersOnlyReachTheirOwnSessions() throws Exception {
        createUser(institute, Role.TEACHER, "other@x.lk");
        Cookie other = login(slug, "other@x.lk", PASSWORD);
        Long kasun = student("Kasun", true);
        String path = "/api/sessions/" + session;

        getAs(slug, other, "/api/sessions").andExpect(jsonPath("$.length()").value(0));
        getAs(slug, other, "/api/sessions?courseId=" + physics).andExpect(status().isForbidden());
        getAs(slug, other, path).andExpect(status().isForbidden());
        getAs(slug, other, path + "/attendance").andExpect(status().isForbidden());
        scan(slug, other, session, "TS-00001").andExpect(status().isForbidden());
        mark(other, kasun, "PRESENT").andExpect(status().isForbidden());
        putAs(slug, other, path + "/close", null).andExpect(status().isForbidden());

        getAs(slug, teacher, "/api/sessions").andExpect(jsonPath("$.length()").value(1));
        scan(slug, teacher, session, "TS-00001").andExpect(jsonPath("$.result").value("MARKED"));
    }

    @Test
    void parentsAndStudentsSeeOnlyTheirOwnAttendance() throws Exception {
        Long parent = createUser(institute, Role.PARENT, "parent@x.lk");
        for (String name : List.of("Kid One", "Kid Two")) {
            Long kid = idFrom(registerStudent(slug, staff, Map.of("student", studentDetails(name),
                    "parent", Map.of("existingParentId", parent), "login", Map.of("password", PASSWORD))), "$.id");
            enrollStudent(slug, staff, kid, physics);
        }
        Long stranger = student("Stranger", true);
        scan(slug, staff, session, "TS-00001");
        close(session);

        Cookie parentCookie = login(slug, "parent@x.lk", PASSWORD);
        getAs(slug, parentCookie, "/api/attendance/mine")
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].studentName").value("Kid One"))
                .andExpect(jsonPath("$[0].present").value(1))
                .andExpect(jsonPath("$[1].present").value(0))
                .andExpect(jsonPath("$[1].total").value(1))
                .andExpect(jsonPath("$[1].sessions[0].status").value("ABSENT"));
        getAs(slug, login(slug, "TS-00002", PASSWORD), "/api/attendance/mine")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].studentName").doesNotExist());
        getAs(slug, staff, "/api/students/" + stranger + "/attendance")
                .andExpect(jsonPath("$[0].courseName").value("Physics"));

        getAs(slug, parentCookie, "/api/students/" + stranger + "/attendance").andExpect(status().isForbidden());
        getAs(slug, parentCookie, "/api/sessions/" + session + "/attendance").andExpect(status().isForbidden());
        scan(slug, parentCookie, session, "TS-00001").andExpect(status().isForbidden());
    }

    // ---- Helpers ----

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private Long student(String name, boolean enrolled) throws Exception {
        Long id = idFrom(registerStudent(slug, staff, name), "$.id");
        if (enrolled) {
            enrollStudent(slug, staff, id, physics);
        }
        return id;
    }

    private ResultActions roster() throws Exception {
        return getAs(slug, staff, "/api/sessions/" + session + "/attendance").andExpect(status().isOk());
    }

    private ResultActions close(Long sessionId) throws Exception {
        return putAs(slug, staff, "/api/sessions/" + sessionId + "/close", null);
    }

    private ResultActions mark(Cookie user, Long studentId, String value) throws Exception {
        return putAs(slug, user, "/api/sessions/" + session + "/attendance/" + studentId, Map.of("status", value));
    }
}
