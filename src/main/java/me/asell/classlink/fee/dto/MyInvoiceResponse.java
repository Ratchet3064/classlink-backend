package me.asell.classlink.fee.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import me.asell.classlink.fee.FeeInvoice;
import me.asell.classlink.fee.FeeRules;
import me.asell.classlink.fee.InvoiceStatus;

/**
 * An invoice as a student or parent sees it. Leaves out the waive reason, which is an internal
 * office note. {@code studentName} is set only for parents.
 */
public record MyInvoiceResponse(
        Long id,
        String studentName,
        String courseName,
        YearMonth month,
        BigDecimal amount,
        InvoiceStatus status,
        boolean overdue,
        String receiptNo,
        LocalDate paidOn) {

    public static MyInvoiceResponse of(FeeInvoice i, LocalDate today, boolean showStudentName) {
        return new MyInvoiceResponse(i.getId(), showStudentName ? i.getStudent().getFullName() : null,
                i.getCourse().getName(), i.getMonth(), i.getAmount(), i.getStatus(), FeeRules.isOverdue(i, today),
                i.getPayment() == null ? null : i.getPayment().getReceiptNo(),
                i.getPayment() == null ? null : i.getPayment().getPaidAt().toLocalDate());
    }
}
