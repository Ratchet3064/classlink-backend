package me.asell.classlink.fee;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteRepository;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The nightly job creates invoices for every institute, each stamped with its own institute id. */
class FeeSchedulerTest extends IntegrationTest {

    @Autowired
    InstituteRepository instituteRepository;

    @Autowired
    InvoiceService invoiceService;

    @Autowired
    FeeInvoiceRepository invoiceRepository;

    @Autowired
    Clock clock;

    @Test
    void createsTheMonthsInvoicesInEveryInstitute() throws Exception {
        Institute a = instituteWithOneEnrolment("job-a");
        Institute b = instituteWithOneEnrolment("job-b");
        // Enrolling already created this month's invoices, so pretend it is the 1st of next month.
        YearMonth nextMonth = YearMonth.now(clock).plusMonths(1);
        Clock firstOfNextMonth = Clock.fixed(
                nextMonth.atDay(1).atTime(0, 15).atZone(clock.getZone()).toInstant(), clock.getZone());
        FeeScheduler scheduler = new FeeScheduler(instituteRepository, invoiceService, firstOfNextMonth);

        scheduler.createInvoicesForThisMonth();
        scheduler.createInvoicesForThisMonth(); // the next night: nothing new

        for (Institute institute : List.of(a, b)) {
            List<FeeInvoice> invoices = TenantContext.runAs(institute.getId(), invoiceRepository::findAll);
            assertThat(invoices).hasSize(2).allMatch(i -> i.getInstituteId().equals(institute.getId()));
            assertThat(invoices).filteredOn(i -> i.getMonth().equals(nextMonth)).hasSize(1);
        }
        assertThat(TenantContext.get()).isNull();
    }

    private Institute instituteWithOneEnrolment(String prefix) throws Exception {
        String slug = uniqueSlug(prefix);
        Institute institute = createInstitute(slug);
        Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
        Long teacher = createUser(institute, Role.TEACHER, "teacher@x.lk");
        Long course = createCourse(slug, owner, "Physics", teacher, null);
        Long student = idFrom(registerStudent(slug, owner, "Kid"), "$.id");
        enrollStudent(slug, owner, student, course);
        return institute;
    }
}
