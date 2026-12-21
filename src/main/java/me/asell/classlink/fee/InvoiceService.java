package me.asell.classlink.fee;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.asell.classlink.audit.AuditService;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.common.PageResponse;
import me.asell.classlink.fee.FeeInvoiceRepository.CourseStatusTotal;
import me.asell.classlink.fee.dto.CourseFeeSummary;
import me.asell.classlink.fee.dto.InvoiceResponse;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.tenant.InstituteService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creating, listing and waiving monthly fee invoices. */
@Service
public class InvoiceService {

    public static final int PAGE_SIZE = 50;

    private final FeeInvoiceRepository invoiceRepository;
    private final StudentRepository studentRepository;
    private final InstituteService instituteService;
    private final AuditService auditService;
    private final Clock clock;

    public InvoiceService(FeeInvoiceRepository invoiceRepository, StudentRepository studentRepository,
                          InstituteService instituteService, AuditService auditService, Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.studentRepository = studentRepository;
        this.instituteService = instituteService;
        this.auditService = auditService;
        this.clock = clock;
    }

    /**
     * Creates the month's missing invoices for the current institute and returns how many.
     * Safe to repeat: enrolments that already have an invoice for the month are skipped.
     * The institute lock stops the nightly job and the button from running at the same time.
     */
    @Transactional
    public int generateForMonth(YearMonth month) {
        if (month.isAfter(YearMonth.now(clock).plusMonths(1))) {
            throw new BadRequestException("Invoices can be created up to one month ahead");
        }
        instituteService.lockCurrent();
        LocalDateTime now = LocalDateTime.now(clock);
        List<FeeInvoice> missing = invoiceRepository
                .findEnrollmentsWithoutInvoice(month, month.atEndOfMonth()).stream()
                .map(e -> new FeeInvoice(e.getStudent(), e.getCourse(), month, now))
                .toList();
        invoiceRepository.saveAll(missing);
        return missing.size();
    }

    /**
     * A student who joins (or rejoins) a class owes the full fee for the current month.
     * Called by EnrollmentService inside its transaction. Does nothing if the invoice exists,
     * the class is free or the student is inactive.
     */
    @Transactional
    public void createForEnrollment(Enrollment enrollment) {
        YearMonth month = YearMonth.now(clock);
        boolean free = enrollment.getCourse().getMonthlyFee().signum() == 0;
        if (free || !enrollment.getStudent().isActive() || invoiceRepository.existsByStudentIdAndCourseIdAndMonth(
                enrollment.getStudent().getId(), enrollment.getCourse().getId(), month)) {
            return;
        }
        invoiceRepository.save(new FeeInvoice(
                enrollment.getStudent(), enrollment.getCourse(), month, LocalDateTime.now(clock)));
    }

    /** Whether the student owes anything for this month or earlier. Next month's invoice doesn't count yet. */
    @Transactional(readOnly = true)
    public FeeStatus feeStatus(Long studentId) {
        LocalDate today = LocalDate.now(clock);
        List<FeeInvoice> unpaid = invoiceRepository.findByStudentIdOrderByMonthDescIdAsc(studentId).stream()
                .filter(i -> i.getStatus() == InvoiceStatus.UNPAID && !i.getMonth().isAfter(YearMonth.from(today)))
                .toList();
        if (unpaid.isEmpty()) {
            return FeeStatus.NONE;
        }
        return unpaid.stream().anyMatch(i -> FeeRules.isOverdue(i, today)) ? FeeStatus.OVERDUE : FeeStatus.UNPAID;
    }

    /** The institute gives up this fee. Needs a reason and is written to the audit log. */
    @Transactional
    public InvoiceResponse waive(Long id, String reason) {
        instituteService.lockCurrent(); // so it can't be paid at another counter at the same moment
        FeeInvoice invoice = invoiceRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Invoice not found"));
        if (invoice.getStatus() != InvoiceStatus.UNPAID) {
            throw new ConflictException("Only an unpaid invoice can be waived");
        }
        invoice.waive(reason.trim());
        auditService.record("FEE_WAIVED", "fee_invoice", invoice.getId(),
                auditValue(invoice, InvoiceStatus.UNPAID), auditValue(invoice, InvoiceStatus.WAIVED), reason.trim());
        return InvoiceResponse.of(invoice, LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> search(YearMonth month, Long courseId, InvoiceStatus status,
                                                String query, int page) {
        LocalDate today = LocalDate.now(clock);
        return PageResponse.of(
                invoiceRepository.search(month, courseId, status, query.trim(),
                        PageRequest.of(Math.max(page, 0), PAGE_SIZE)),
                invoice -> InvoiceResponse.of(invoice, today));
    }

    /** One student's fee history, newest month first. */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> forStudent(Long studentId) {
        if (studentRepository.findById(studentId).isEmpty()) {
            throw new NotFoundException("Student not found");
        }
        LocalDate today = LocalDate.now(clock);
        return invoiceRepository.findByStudentIdOrderByMonthDescIdAsc(studentId).stream()
                .map(invoice -> InvoiceResponse.of(invoice, today)).toList();
    }

    /** Expected, paid, waived and unpaid per class for one month. */
    @Transactional(readOnly = true)
    public List<CourseFeeSummary> summary(YearMonth month) {
        // The query returns one row per class and status; add them up into one row per class.
        Map<Long, CourseFeeSummary> byCourse = new LinkedHashMap<>();
        for (CourseStatusTotal t : invoiceRepository.totalsByCourseAndStatus(month)) {
            CourseFeeSummary s = byCourse.getOrDefault(t.getCourseId(), new CourseFeeSummary(t.getCourseId(),
                    t.getCourseName(), 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
            byCourse.put(t.getCourseId(), new CourseFeeSummary(s.courseId(), s.courseName(),
                    s.invoices() + t.getInvoices(),
                    s.expected().add(t.getAmount()),
                    s.paid().add(amountIf(t, InvoiceStatus.PAID)),
                    s.waived().add(amountIf(t, InvoiceStatus.WAIVED)),
                    s.unpaid().add(amountIf(t, InvoiceStatus.UNPAID))));
        }
        return List.copyOf(byCourse.values());
    }

    private static BigDecimal amountIf(CourseStatusTotal total, InvoiceStatus status) {
        return total.getStatus() == status ? total.getAmount() : BigDecimal.ZERO;
    }

    /** What the owner reads in the audit log: enough to know which fee it was. */
    private static Map<String, Object> auditValue(FeeInvoice invoice, InvoiceStatus status) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("status", status);
        value.put("student", invoice.getStudent().getStudentCode());
        value.put("class", invoice.getCourse().getName());
        value.put("month", invoice.getMonth().toString());
        value.put("amount", invoice.getAmount());
        return value;
    }
}
