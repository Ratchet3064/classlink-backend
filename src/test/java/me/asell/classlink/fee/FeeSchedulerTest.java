package me.asell.classlink.fee;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import me.asell.classlink.notification.Notification;
import me.asell.classlink.notification.NotificationRepository;
import me.asell.classlink.notification.NotificationType;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteRepository;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The nightly job creates invoices and sends overdue notices for every institute, each stamped
 * with its own institute id.
 */
class FeeSchedulerTest extends IntegrationTest {

    @Autowired
    InstituteRepository instituteRepository;

    @Autowired
    InvoiceService invoiceService;

    @Autowired
    OverdueFeeNotifier overdueFeeNotifier;

    @Autowired
    FeeInvoiceRepository invoiceRepository;

    @Autowired
    NotificationRepository notificationRepository;

    @Autowired
    Clock clock;

    @Test
    void createsTheMonthsInvoicesAndTellsAboutOverdueOnesInEveryInstitute() throws Exception {
        Institute a = instituteWithOneEnrolment("job-a");
        Institute b = instituteWithOneEnrolment("job-b");
        // Enrolling created this month's invoices today. The job runs on a night in next month when
        // this month's invoice is past its due date (at most 7 days after today) and next month's is
        // not due yet (the 10th): the 1st of next month, or 8 days from today if that is later.
        LocalDate today = LocalDate.now(clock);
        YearMonth nextMonth = YearMonth.from(today).plusMonths(1);
        LocalDate night = today.plusDays(8).isAfter(nextMonth.atDay(1)) ? today.plusDays(8) : nextMonth.atDay(1);
        FeeScheduler scheduler = new FeeScheduler(instituteRepository, invoiceService, overdueFeeNotifier,
                Clock.fixed(night.atTime(0, 15).atZone(clock.getZone()).toInstant(), clock.getZone()));

        scheduler.createInvoicesForThisMonth();
        scheduler.createInvoicesForThisMonth(); // the next night: nothing new

        for (Institute institute : List.of(a, b)) {
            List<FeeInvoice> invoices = TenantContext.runAs(institute.getId(), invoiceRepository::findAll);
            assertThat(invoices).hasSize(2).allMatch(i -> i.getInstituteId().equals(institute.getId()));
            assertThat(invoices).filteredOn(i -> i.getMonth().equals(nextMonth)).hasSize(1);
            // Only this month's invoice is overdue, and the parent is told once.
            assertThat(invoices).filteredOn(i -> i.getOverdueNotifiedAt() != null).singleElement()
                    .matches(i -> i.getMonth().equals(nextMonth.minusMonths(1)));
            List<Notification> notices = TenantContext.runAs(institute.getId(), notificationRepository::findAll);
            assertThat(notices).singleElement().matches(n -> n.getType() == NotificationType.FEES_OVERDUE
                    && n.getInstituteId().equals(institute.getId()));
        }
        assertThat(TenantContext.get()).isNull();
    }

    private Institute instituteWithOneEnrolment(String prefix) throws Exception {
        String slug = uniqueSlug(prefix);
        Institute institute = createInstitute(slug);
        Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
        Long teacher = createUser(institute, Role.TEACHER, "teacher@x.lk");
        Long parent = createUser(institute, Role.PARENT, "parent@x.lk");
        Long course = createCourse(slug, owner, "Physics", teacher, null);
        Long student = idFrom(registerStudent(slug, owner, Map.of("student", studentDetails("Kid"),
                "parent", Map.of("existingParentId", parent))), "$.id");
        enrollStudent(slug, owner, student, course);
        return institute;
    }
}
