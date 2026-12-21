package me.asell.classlink.fee;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import me.asell.classlink.course.Course;
import org.junit.jupiter.api.Test;

class FeeRulesTest {

    @Test
    void anUnpaidInvoiceIsOverdueAfterTheTenth() {
        Course course = new Course("Physics", "Physics", 12, null, null, new BigDecimal("2500.00"));
        FeeInvoice invoice = new FeeInvoice(null, course, YearMonth.of(2026, 12));

        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2026, 12, 10))).isFalse();
        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2026, 12, 11))).isTrue();
        invoice.waive("Scholarship");
        assertThat(FeeRules.isOverdue(invoice, LocalDate.of(2027, 1, 1))).isFalse();
    }
}
