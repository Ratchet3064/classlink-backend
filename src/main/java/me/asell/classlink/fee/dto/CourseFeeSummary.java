package me.asell.classlink.fee.dto;

import java.math.BigDecimal;

/** One class's fees for a month. expected = paid + waived + unpaid. */
public record CourseFeeSummary(
        Long courseId,
        String courseName,
        long invoices,
        BigDecimal expected,
        BigDecimal paid,
        BigDecimal waived,
        BigDecimal unpaid) {
}
