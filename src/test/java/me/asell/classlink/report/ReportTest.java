package me.asell.classlink.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import me.asell.classlink.report.dto.OwnerDashboard;
import me.asell.classlink.report.dto.OwnerDashboard.CourseAttendance;
import me.asell.classlink.report.dto.OwnerDashboard.ResultRow;
import me.asell.classlink.report.dto.OwnerDashboard.UnpaidRow;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The owner's dashboard. Physics: Kasun (TS-00001), Dilini (TS-00002), Nimal (TS-00003).
 * Maths: Amal (TS-00004). Both classes are held every day, so there is a session today.
 */
class ReportTest extends IntegrationTest {

    @Autowired
    ReportService reportService;

    @Autowired
    Clock clock;

    String slug;
    Institute institute;
    Cookie owner;
    LocalDate today;
    Long physics;
    Long maths;
    Long kasun;
    Long dilini;
    Long nimal;
    Long amal;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("report");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        today = LocalDate.now(clock);
        Long teacher = createUser(institute, Role.TEACHER, "teacher@x.lk");
        physics = createDailyCourse(slug, owner, "Physics", teacher);
        maths = createDailyCourse(slug, owner, "Maths", teacher);
        kasun = student("Kasun", physics);
        dilini = student("Dilini", physics);
        nimal = student("Nimal", physics);
        amal = student("Amal", maths);
    }

    @Test
    void incomeIsCountedInTheMonthTheMoneyWasTaken() throws Exception {
        pay(kasun);
        pay(dilini);
        putAs(slug, owner, "/api/invoices/" + invoiceIds(slug, owner, nimal).get(0) + "/waive",
                Map.of("reason", "Scholarship")).andExpect(status().isOk());
        // Amal's invoice stays unpaid.

        OwnerDashboard now = dashboardOn(today);
        assertThat(now.income().months()).hasSize(ReportService.MONTHS).last().isEqualTo(YearMonth.from(today));
        assertThat(now.income().totals().get(5)).isEqualByComparingTo("5000");
        assertThat(now.headline().receivedThisMonth()).isEqualByComparingTo("5000");
        assertThat(now.income().courses()).singleElement()
                .satisfies(c -> assertThat(c.courseName()).isEqualTo("Physics"))
                .satisfies(c -> assertThat(c.amounts().get(5)).isEqualByComparingTo("5000"));

        // A month later the same money sits in the previous month's column, and nothing came in since.
        OwnerDashboard nextMonth = dashboardOn(today.plusMonths(1));
        assertThat(nextMonth.income().totals().get(4)).isEqualByComparingTo("5000");
        assertThat(nextMonth.income().totals().get(5)).isEqualByComparingTo("0");
        assertThat(nextMonth.headline().receivedThisMonth()).isEqualByComparingTo("0");
    }

    @Test
    void unpaidFeesBecomeOverdueByTheFeeRules() throws Exception {
        pay(kasun);
        pay(dilini);
        pay(nimal);

        OwnerDashboard now = dashboardOn(today);
        assertThat(now.unpaid()).singleElement().satisfies(row -> {
            assertThat(row.courseName()).isEqualTo("Maths");
            assertThat(row.invoices()).isEqualTo(1);
            assertThat(row.amount()).isEqualByComparingTo("2500");
            assertThat(row.overdue()).isEqualByComparingTo("0"); // at least 7 days to pay
        });

        OwnerDashboard nextMonth = dashboardOn(today.plusMonths(1));
        assertThat(nextMonth.unpaid()).extracting(UnpaidRow::overdue)
                .singleElement().satisfies(overdue -> assertThat(overdue).isEqualByComparingTo("2500"));
        assertThat(nextMonth.headline().overdue()).isEqualByComparingTo("2500");
    }

    @Test
    void onlyClosedSessionsCountForAttendance() throws Exception {
        Long physicsToday = sessionOn(slug, owner, physics, today);
        scan(slug, owner, physicsToday, "TS-00001").andExpect(jsonPath("$.result").value("MARKED"));
        scan(slug, owner, physicsToday, "TS-00002").andExpect(jsonPath("$.result").value("MARKED"));
        putAs(slug, owner, "/api/sessions/" + physicsToday + "/close", null).andExpect(status().isOk()); // Nimal absent
        // Maths is still open with only Amal marked present: it must not count as 100 %.
        scan(slug, owner, sessionOn(slug, owner, maths, today), "TS-00004")
                .andExpect(jsonPath("$.result").value("MARKED"));

        OwnerDashboard now = dashboardOn(today);
        assertThat(now.headline().attendancePercent()).isEqualByComparingTo("66.7");
        assertThat(now.attendance().weeks()).hasSize(ReportService.WEEKS);
        assertThat(now.attendance().weeks().get(ReportService.WEEKS - 1).marked()).isEqualTo(3);
        assertThat(now.attendance().weeks().get(0).percent()).isNull();
        assertThat(now.attendance().courses()).singleElement().satisfies((CourseAttendance c) -> {
            assertThat(c.courseName()).isEqualTo("Physics");
            assertThat(c.lastFourWeeks()).isEqualByComparingTo("66.7");
            assertThat(c.previousFourWeeks()).isNull();
        });
    }

    @Test
    void resultsLeaveOutAbsentStudentsAndPapersWithoutMarks() throws Exception {
        Long unitTest = paper(physics, "Unit test", 50);
        saveMarks(unitTest, List.of(mark(kasun, 40), mark(dilini, 30))); // Nimal absent: average 35 of 50 = 70 %
        Long model = paper(physics, "Model paper", 100);
        saveMarks(model, List.of(mark(kasun, 90))); // 90 %
        paper(physics, "Next week", 100); // no marks yet

        OwnerDashboard now = dashboardOn(today);
        assertThat(now.results()).singleElement().satisfies((ResultRow r) -> {
            assertThat(r.courseName()).isEqualTo("Physics");
            assertThat(r.papers()).isEqualTo(2);
            assertThat(r.averagePercent()).isEqualByComparingTo("80.0");
            assertThat(r.latestTitle()).isEqualTo("Model paper");
            assertThat(r.latestAveragePercent()).isEqualByComparingTo("90.0");
        });
    }

    @Test
    void onlyTheOwnerSeesTheDashboard() throws Exception {
        pay(kasun);
        getAs(slug, owner, "/api/reports/dashboard")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headline.activeStudents").value(4))
                .andExpect(jsonPath("$.income.months.length()").value(ReportService.MONTHS));

        createUser(institute, Role.STAFF, "staff@x.lk");
        getAs(slug, login(slug, "staff@x.lk", PASSWORD), "/api/reports/dashboard").andExpect(status().isForbidden());
        getAs(slug, login(slug, "teacher@x.lk", PASSWORD), "/api/reports/dashboard").andExpect(status().isForbidden());
        createUser(institute, Role.PARENT, "parent@x.lk");
        getAs(slug, login(slug, "parent@x.lk", PASSWORD), "/api/reports/dashboard").andExpect(status().isForbidden());
    }

    // ---- Helpers ----

    private OwnerDashboard dashboardOn(LocalDate day) {
        return TenantContext.runAs(institute.getId(), () -> reportService.dashboard(day));
    }

    private Long student(String name, Long courseId) throws Exception {
        Long id = idFrom(registerStudent(slug, owner, name), "$.id");
        enrollStudent(slug, owner, id, courseId); // also creates this month's invoice of 2500
        return id;
    }

    private void pay(Long studentId) throws Exception {
        payInvoices(slug, owner, studentId, invoiceIds(slug, owner, studentId)).andExpect(status().isCreated());
    }

    private Long paper(Long courseId, String title, int maxMarks) throws Exception {
        return idFrom(postAs(slug, owner, "/api/courses/" + courseId + "/papers",
                Map.of("title", title, "heldOn", today.toString(), "maxMarks", maxMarks))
                .andExpect(status().isCreated()), "$.id");
    }

    private static Map<String, Object> mark(Long studentId, int score) {
        return Map.of("studentId", studentId, "score", BigDecimal.valueOf(score));
    }

    private void saveMarks(Long paperId, List<Map<String, Object>> marks) throws Exception {
        putAs(slug, owner, "/api/papers/" + paperId + "/marks", Map.of("marks", marks)).andExpect(status().isOk());
    }
}
