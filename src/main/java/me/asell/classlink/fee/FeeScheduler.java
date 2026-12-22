package me.asell.classlink.fee;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteRepository;
import me.asell.classlink.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Creates the current month's invoices for every institute, every night at 00:15.
 * It runs daily, not only on the 1st, so a night when the server was down is caught up the next
 * night; on most nights there is nothing left to create. Then it tells students and parents about
 * invoices that have just become overdue (OverdueFeeNotifier).
 */
@Component
public class FeeScheduler {

    private static final Logger log = LoggerFactory.getLogger(FeeScheduler.class);

    private final InstituteRepository instituteRepository;
    private final InvoiceService invoiceService;
    private final OverdueFeeNotifier overdueFeeNotifier;
    private final Clock clock;

    public FeeScheduler(InstituteRepository instituteRepository, InvoiceService invoiceService,
                        OverdueFeeNotifier overdueFeeNotifier, Clock clock) {
        this.instituteRepository = instituteRepository;
        this.invoiceService = invoiceService;
        this.overdueFeeNotifier = overdueFeeNotifier;
        this.clock = clock;
    }

    /**
     * There is no HTTP request here, so no subdomain and no tenant. We set the tenant ourselves
     * with runAs, once per institute; each institute gets its own transaction.
     */
    @Scheduled(cron = "0 15 0 * * *", zone = "Asia/Colombo")
    public void createInvoicesForThisMonth() {
        YearMonth month = YearMonth.now(clock);
        for (Institute institute : instituteRepository.findByActiveTrue()) {
            try {
                int created = TenantContext.runAs(institute.getId(), () -> invoiceService.generateForMonth(month));
                if (created > 0) {
                    log.info("Created {} invoices for {} ({})", created, institute.getSlug(), month);
                }
                int told = TenantContext.runAs(institute.getId(),
                        () -> overdueFeeNotifier.notifyOverdue(LocalDateTime.now(clock)));
                if (told > 0) {
                    log.info("Told {} students of {} about overdue fees", told, institute.getSlug());
                }
            } catch (RuntimeException e) {
                // One institute's problem must not stop the others.
                log.error("Could not create invoices for {} ({})", institute.getSlug(), month, e);
            }
        }
    }
}
