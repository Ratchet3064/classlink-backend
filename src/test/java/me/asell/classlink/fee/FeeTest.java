package me.asell.classlink.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import me.asell.classlink.audit.AuditService;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** Monthly invoices, payments with receipts, waivers and the audit log page. */
class FeeTest extends IntegrationTest {

    @Autowired
    PaymentService paymentService;

    @Autowired
    Clock clock;

    @Autowired
    FeeInvoiceRepository invoiceRepository;

    @Autowired
    StudentRepository studentRepository;

    @Autowired
    EnrollmentRepository enrollmentRepository;

    @Autowired
    InstituteService instituteService;

    @Autowired
    AuditService auditService;

    @Autowired
    TransactionTemplate transactionTemplate;

    String slug;
    Institute institute;
    Cookie staff;
    Long staffId;
    Long teacherId;
    Long physics;
    YearMonth thisMonth;
    YearMonth nextMonth;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("fee");
        institute = createInstitute(slug);
        staffId = createUser(institute, Role.STAFF, "staff@x.lk");
        staff = login(slug, "staff@x.lk", PASSWORD);
        teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
        physics = createCourse(slug, staff, "Physics", teacherId, null); // fee 2500
        thisMonth = YearMonth.now(clock);
        nextMonth = thisMonth.plusMonths(1);
    }

    // ---- Creating invoices ----

    @Test
    void enrollingCreatesThisMonthsInvoiceOnlyOnce() throws Exception {
        Long student = newStudent("Kasun");
        Long enrollment = enroll(student, physics);

        getAs(slug, staff, "/api/students/" + student + "/invoices")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].month").value(thisMonth.toString()))
                .andExpect(jsonPath("$[0].amount").value(2500.0))
                .andExpect(jsonPath("$[0].status").value("UNPAID"));

        // Leaving and rejoining in the same month does not charge twice.
        putAs(slug, staff, "/api/enrollments/" + enrollment + "/leave", null).andExpect(status().isOk());
        enroll(student, physics);
        getAs(slug, staff, "/api/students/" + student + "/invoices").andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void generatingIsSafeToRepeatAndSkipsThoseWhoOweNothing() throws Exception {
        Long stoppedCourse = createCourse(slug, staff, "Stopped", teacherId, null);
        Map<String, Object> freeBody = courseBody("Free", teacherId, null);
        freeBody.put("monthlyFee", 0);
        Long freeCourse = idFrom(postAs(slug, staff, "/api/courses", freeBody), "$.id");

        Long active = newStudent("Active");
        Long inactive = newStudent("Inactive");
        Long left = newStudent("Left");
        enroll(active, physics);
        enroll(active, stoppedCourse);
        enroll(active, freeCourse);
        enroll(inactive, physics);
        Long leftEnrollment = enroll(left, physics);
        putAs(slug, staff, "/api/courses/" + stoppedCourse + "/active", Map.of("active", false));
        putAs(slug, staff, "/api/students/" + inactive + "/active", Map.of("active", false));
        putAs(slug, staff, "/api/enrollments/" + leftEnrollment + "/leave", null);

        generate(nextMonth, 1); // only the active student in Physics
        generate(nextMonth, 0);
        getAs(slug, staff, "/api/invoices?month=" + nextMonth)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].studentName").value("Active"))
                .andExpect(jsonPath("$.items[0].courseName").value("Physics"));

        // Nobody is charged for months before they joined, and not far into the future.
        generate(thisMonth.minusMonths(1), 0);
        postAs(slug, staff, "/api/invoices/generate", Map.of("month", thisMonth.plusMonths(2).toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void changingTheClassFeeOnlyChangesNewInvoices() throws Exception {
        Long student = newStudent("Kasun");
        enroll(student, physics);
        Map<String, Object> body = courseBody("Physics", teacherId, null);
        body.put("monthlyFee", 3000);
        putAs(slug, staff, "/api/courses/" + physics, body).andExpect(status().isOk());
        generate(nextMonth, 1);

        getAs(slug, staff, "/api/students/" + student + "/invoices")
                .andExpect(jsonPath("$[0].month").value(nextMonth.toString())) // newest first
                .andExpect(jsonPath("$[0].amount").value(3000.0))
                .andExpect(jsonPath("$[1].amount").value(2500.0));
    }

    @Test
    void aStudentWhoJoinsOnThe25thIsNotOverdueForSevenDays() throws Exception {
        Long student = newStudent("Late Joiner");
        enroll(student, physics); // this month's invoice; below, the same student joins on the 25th of next month
        LocalDate joined = nextMonth.atDay(25);

        TenantContext.runAs(institute.getId(), () -> transactionTemplate.execute(tx -> {
            invoicesOn(joined).createForEnrollment(
                    enrollmentRepository.findByStudentIdAndCourseId(student, physics).orElseThrow());
            return null;
        }));

        assertThat(isNextMonthOverdue(student, joined)).isFalse();
        assertThat(isNextMonthOverdue(student, joined.plusDays(7))).isFalse();
        assertThat(isNextMonthOverdue(student, joined.plusDays(8))).isTrue();
    }

    // ---- Paying ----

    @Test
    void onePaymentPaysSeveralInvoicesWithOneReceipt() throws Exception {
        Long maths = createCourse(slug, staff, "Maths", teacherId, null);
        Long student = newStudent("Kasun");
        enroll(student, physics);
        enroll(student, maths);

        Long receipt = idFrom(pay(student, invoicesOf(student))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receiptNo").value("R000001"))
                .andExpect(jsonPath("$.total").value(5000.0))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.instituteName").value("Institute " + slug))
                .andExpect(jsonPath("$.receivedBy").value("User staff@x.lk")), "$.id");

        getAs(slug, staff, "/api/payments/" + receipt)
                .andExpect(jsonPath("$.total").value(5000.0))
                .andExpect(jsonPath("$.lines.length()").value(2));
        getAs(slug, staff, "/api/invoices?month=" + thisMonth + "&status=PAID")
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].receiptNo").value("R000001"));

        Long other = newStudent("Dilini");
        enroll(other, physics);
        pay(other, invoicesOf(other)).andExpect(jsonPath("$.receiptNo").value("R000002"));
    }

    @Test
    void onlyThisStudentsUnpaidInvoicesCanBePaid() throws Exception {
        Long kasun = newStudent("Kasun");
        Long dilini = newStudent("Dilini");
        enroll(kasun, physics);
        enroll(dilini, physics);
        List<Long> kasunsInvoices = invoicesOf(kasun);

        pay(dilini, kasunsInvoices).andExpect(status().isBadRequest());
        pay(kasun, List.of()).andExpect(status().isBadRequest());
        pay(kasun, kasunsInvoices).andExpect(status().isCreated());
        pay(kasun, kasunsInvoices).andExpect(status().isConflict());
    }

    @Test
    void twoCountersCannotTakeMoneyForTheSameInvoice() throws Exception {
        Long student = newStudent("Kasun");
        enroll(student, physics);
        Set<Long> invoices = Set.copyOf(invoicesOf(student));
        CurrentUser actor = new CurrentUser(staffId, institute.getId(), Role.STAFF, "Staff");

        Callable<Boolean> payOnce = () -> TenantContext.runAs(institute.getId(), () -> {
            try {
                paymentService.pay(actor, student, invoices, PaymentMethod.CASH);
                return true;
            } catch (ConflictException e) {
                return false;
            }
        });
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Boolean> results = new ArrayList<>();
            for (Future<Boolean> f : pool.invokeAll(Collections.nCopies(4, payOnce))) {
                results.add(f.get());
            }
            assertThat(results).containsOnlyOnce(true).hasSize(4);
        } finally {
            pool.shutdown();
        }
    }

    // ---- Waiving, summary and the audit log ----

    @Test
    void waivingNeedsAReasonAndIsAudited() throws Exception {
        Long student = newStudent("Kasun");
        enroll(student, physics);
        Long invoice = invoicesOf(student).get(0);
        String waive = "/api/invoices/" + invoice + "/waive";

        putAs(slug, staff, waive, Map.of("reason", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.reason").exists());
        putAs(slug, staff, waive, Map.of("reason", "Scholarship"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAIVED"));
        putAs(slug, staff, waive, Map.of("reason", "Again")).andExpect(status().isConflict());
        pay(student, List.of(invoice)).andExpect(status().isConflict());

        getAs(slug, staff, "/api/audit-log").andExpect(status().isForbidden());
        Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
        getAs(slug, owner, "/api/audit-log")
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].action").value("FEE_WAIVED"))
                .andExpect(jsonPath("$.items[0].actorName").value("User staff@x.lk"))
                .andExpect(jsonPath("$.items[0].reason").value("Scholarship"))
                .andExpect(jsonPath("$.items[0].oldValue", containsString("UNPAID")))
                .andExpect(jsonPath("$.items[0].newValue", containsString("TS-00001")));
    }

    @Test
    void aPaidInvoiceCannotBeWaived() throws Exception {
        Long student = newStudent("Kasun");
        enroll(student, physics);
        List<Long> invoices = invoicesOf(student);
        pay(student, invoices);
        putAs(slug, staff, "/api/invoices/" + invoices.get(0) + "/waive", Map.of("reason", "Oops"))
                .andExpect(status().isConflict());
    }

    @Test
    void summaryAddsUpEachClassAndTheListCanBeFiltered() throws Exception {
        Long maths = createCourse(slug, staff, "Maths", teacherId, null);
        Long paid = newStudent("Paid");
        Long waived = newStudent("Waived");
        Long unpaid = newStudent("Unpaid");
        enroll(paid, physics);
        enroll(waived, physics);
        enroll(unpaid, physics);
        enroll(unpaid, maths);
        pay(paid, invoicesOf(paid));
        putAs(slug, staff, "/api/invoices/" + invoicesOf(waived).get(0) + "/waive", Map.of("reason", "Sibling"));

        getAs(slug, staff, "/api/invoices/summary?month=" + thisMonth)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].courseName").value("Maths"))
                .andExpect(jsonPath("$[1].invoices").value(3))
                .andExpect(jsonPath("$[1].expected").value(7500.0))
                .andExpect(jsonPath("$[1].paid").value(2500.0))
                .andExpect(jsonPath("$[1].waived").value(2500.0))
                .andExpect(jsonPath("$[1].unpaid").value(2500.0));

        String list = "/api/invoices?month=" + thisMonth;
        getAs(slug, staff, list).andExpect(jsonPath("$.totalItems").value(4));
        getAs(slug, staff, list + "&status=UNPAID").andExpect(jsonPath("$.totalItems").value(2));
        getAs(slug, staff, list + "&status=UNPAID&courseId=" + maths).andExpect(jsonPath("$.totalItems").value(1));
        getAs(slug, staff, list + "&q=waiv").andExpect(jsonPath("$.totalItems").value(1));
    }

    // ---- Who may see what ----

    @Test
    void parentsAndStudentsSeeOnlyTheirOwnFees() throws Exception {
        Long parent = createUser(institute, Role.PARENT, "parent@x.lk");
        Long kid1 = idFrom(registerStudent(slug, staff, Map.of("student", studentDetails("Kid One"),
                "parent", Map.of("existingParentId", parent), "login", Map.of("password", PASSWORD))), "$.id");
        Long kid2 = idFrom(registerStudent(slug, staff, Map.of("student", studentDetails("Kid Two"),
                "parent", Map.of("existingParentId", parent))), "$.id");
        Long stranger = newStudent("Stranger");
        enroll(kid1, physics);
        enroll(kid2, physics);
        enroll(stranger, physics);
        putAs(slug, staff, "/api/invoices/" + invoicesOf(kid2).get(0) + "/waive", Map.of("reason", "Private note"));

        String parentView = getAs(slug, login(slug, "parent@x.lk", PASSWORD), "/api/fees/mine")
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(parentView).contains("Kid One", "Kid Two").doesNotContain("Stranger", "Private note");
        getAs(slug, login(slug, "TS-00001", PASSWORD), "/api/fees/mine")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].studentName").doesNotExist());
    }

    @Test
    void teachersHaveNoAccessToFees() throws Exception {
        Cookie teacher = login(slug, "teacher@x.lk", PASSWORD);
        for (String path : List.of("/api/invoices?month=" + thisMonth, "/api/invoices/summary?month=" + thisMonth,
                "/api/students/1/invoices", "/api/payments/1", "/api/fees/mine", "/api/audit-log")) {
            getAs(slug, teacher, path).andExpect(status().isForbidden());
        }
        postAs(slug, teacher, "/api/invoices/generate", Map.of("month", thisMonth.toString()))
                .andExpect(status().isForbidden());
        postAs(slug, teacher, "/api/payments", Map.of("studentId", 1, "invoiceIds", List.of(1), "method", "CASH"))
                .andExpect(status().isForbidden());
        putAs(slug, teacher, "/api/invoices/1/waive", Map.of("reason", "x")).andExpect(status().isForbidden());
    }

    // ---- Helpers ----

    /** The invoice service as it behaves on the given day. */
    private InvoiceService invoicesOn(LocalDate day) {
        Clock thatDay = Clock.fixed(day.atTime(9, 0).atZone(clock.getZone()).toInstant(), clock.getZone());
        return new InvoiceService(invoiceRepository, studentRepository, instituteService, auditService, thatDay);
    }

    private boolean isNextMonthOverdue(Long studentId, LocalDate today) {
        return TenantContext.runAs(institute.getId(), () -> transactionTemplate.execute(tx ->
                invoicesOn(today).forStudent(studentId).stream()
                        .filter(i -> i.month().equals(nextMonth)).findFirst().orElseThrow().overdue()));
    }

    private Long newStudent(String name) throws Exception {
        return idFrom(registerStudent(slug, staff, name), "$.id");
    }

    private Long enroll(Long studentId, Long courseId) throws Exception {
        return enrollStudent(slug, staff, studentId, courseId);
    }

    private List<Long> invoicesOf(Long studentId) throws Exception {
        return invoiceIds(slug, staff, studentId);
    }

    private ResultActions pay(Long studentId, List<Long> invoices)
            throws Exception {
        return payInvoices(slug, staff, studentId, invoices);
    }

    private void generate(YearMonth month, int expected) throws Exception {
        postAs(slug, staff, "/api/invoices/generate", Map.of("month", month.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(expected));
    }
}
