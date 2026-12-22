package me.asell.classlink.fee;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.fee.dto.ReceiptResponse;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Taking money at the counter and showing receipts. */
@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final FeeInvoiceRepository invoiceRepository;
    private final StudentRepository studentRepository;
    private final UserRepository userRepository;
    private final InstituteService instituteService;
    private final Clock clock;

    public PaymentService(PaymentRepository paymentRepository, FeeInvoiceRepository invoiceRepository,
                          StudentRepository studentRepository, UserRepository userRepository,
                          InstituteService instituteService, Clock clock) {
        this.paymentRepository = paymentRepository;
        this.invoiceRepository = invoiceRepository;
        this.studentRepository = studentRepository;
        this.userRepository = userRepository;
        this.instituteService = instituteService;
        this.clock = clock;
    }

    /**
     * Pays the given invoices of one student in full and returns the receipt.
     *
     * The institute row is locked first. That gives the receipt a unique number, and it means two
     * counters can't take money for the same invoice: the second one waits, then sees it is PAID.
     */
    @Transactional
    public ReceiptResponse pay(CurrentUser actor, Long studentId, Set<Long> invoiceIds, PaymentMethod method) {
        Institute institute = instituteService.lockCurrent();
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new NotFoundException("Student not found"));

        List<FeeInvoice> invoices = invoiceRepository.findAllById(invoiceIds);
        boolean allFromThisStudent = invoices.size() == invoiceIds.size()
                && invoices.stream().allMatch(i -> i.getStudent().getId().equals(studentId));
        if (!allFromThisStudent) {
            throw new BadRequestException("Choose invoices of this student only");
        }
        if (invoices.stream().anyMatch(i -> i.getStatus() != InvoiceStatus.UNPAID)) {
            throw new ConflictException("One of these invoices is already paid or waived. Reload and try again.");
        }

        BigDecimal total = invoices.stream().map(FeeInvoice::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        AppUser receivedBy = userRepository.findById(actor.id())
                .orElseThrow(() -> new NotFoundException("User not found"));
        Payment payment = paymentRepository.save(new Payment(formatReceiptNo(institute.takeNextReceiptNo()),
                student, total, method, LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS), receivedBy));
        invoices.forEach(invoice -> invoice.markPaid(payment));
        return toReceipt(payment);
    }

    @Transactional(readOnly = true)
    public ReceiptResponse receipt(Long paymentId) {
        return toReceipt(paymentRepository.findById(paymentId)
                .orElseThrow(() -> new NotFoundException("Receipt not found")));
    }

    public static String formatReceiptNo(int number) {
        return String.format("R%06d", number);
    }

    private ReceiptResponse toReceipt(Payment payment) {
        // Hibernate writes pending changes (invoices just marked paid) before running this query.
        List<FeeInvoice> invoices = invoiceRepository.findByPaymentIdOrderByMonthAscIdAsc(payment.getId());
        return ReceiptResponse.of(payment, invoices, instituteService.getCurrent().getName());
    }
}
