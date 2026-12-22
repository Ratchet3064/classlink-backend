package me.asell.classlink.fee;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.asell.classlink.notification.NotificationService;
import me.asell.classlink.student.Student;
import me.asell.classlink.tenant.InstituteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** F20: tells students and parents once about each invoice that has become overdue. */
@Service
public class OverdueFeeNotifier {

    private final FeeInvoiceRepository invoiceRepository;
    private final NotificationService notificationService;
    private final InstituteService instituteService;

    public OverdueFeeNotifier(FeeInvoiceRepository invoiceRepository, NotificationService notificationService,
                              InstituteService instituteService) {
        this.invoiceRepository = invoiceRepository;
        this.notificationService = notificationService;
        this.instituteService = instituteService;
    }

    /**
     * One notice per student for the invoices that are overdue and nobody was told about yet.
     * Returns the number of students told. Safe to repeat: each invoice is marked as told.
     */
    @Transactional
    public int notifyOverdue(LocalDateTime now) {
        // The same lock as paying and waiving, so an invoice paid at this moment is not reported.
        instituteService.lockCurrent();
        Map<Student, List<FeeInvoice>> byStudent = new LinkedHashMap<>();
        for (FeeInvoice invoice : invoiceRepository.findUnpaidNotYetNotified()) {
            if (invoice.getStudent().isActive() && FeeRules.isOverdue(invoice, now.toLocalDate())) {
                byStudent.computeIfAbsent(invoice.getStudent(), s -> new ArrayList<>()).add(invoice);
            }
        }
        byStudent.forEach((student, invoices) -> {
            notificationService.feesOverdue(student, invoices);
            invoices.forEach(invoice -> invoice.markOverdueNotified(now));
        });
        return byStudent.size();
    }
}
