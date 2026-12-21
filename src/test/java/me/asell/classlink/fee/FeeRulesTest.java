package me.asell.classlink.fee;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import me.asell.classlink.course.Course;
import org.junit.jupiter.api.Test;

/** Due date = the 10th of the month or 7 days after the invoice date, whichever is later. */
class FeeRulesTest {

    @Test
    void anInvoiceFromTheFirstIsOverdueAfterTheTenth() {
        FeeInvoice invoice = decemberInvoiceCreatedOn(LocalDate.of(2026, 12, 1));

        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2026, 12, 10))).isFalse();
        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2026, 12, 11))).isTrue();
    }

    @Test
    void aStudentWhoJoinsOnThe25thGetsSevenDays() {
        FeeInvoice invoice = decemberInvoiceCreatedOn(LocalDate.of(2026, 12, 25));

        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2026, 12, 25))).isFalse();
        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2027, 1, 1))).isFalse();
        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2027, 1, 2))).isTrue();
    }

    @Test
    void theGracePeriodTakesOverFromTheFourth() {
        assertThat(FeeRules.dueDate(decemberInvoiceCreatedOn(LocalDate.of(2026, 12, 3)))).isEqualTo("2026-12-10");
        assertThat(FeeRules.dueDate(decemberInvoiceCreatedOn(LocalDate.of(2026, 12, 4)))).isEqualTo("2026-12-11");
        // Created a month early: still due on the 10th of its own month.
        assertThat(FeeRules.dueDate(decemberInvoiceCreatedOn(LocalDate.of(2026, 11, 20)))).isEqualTo("2026-12-10");
    }

    @Test
    void aWaivedInvoiceIsNeverOverdue() {
        FeeInvoice invoice = decemberInvoiceCreatedOn(LocalDate.of(2026, 12, 1));
        invoice.waive("Scholarship");

        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2027, 1, 1))).isFalse();
    }

    private static FeeInvoice decemberInvoiceCreatedOn(LocalDate date) {
        Course course = new Course("Physics", "Physics", 12, null, null, new BigDecimal("2500.00"));
        return new FeeInvoice(null, course, YearMonth.of(2026, 12), date.atTime(9, 0));
    }
}
