package me.asell.classlink.fee.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import me.asell.classlink.fee.FeeInvoice;
import me.asell.classlink.fee.FeeRules;
import me.asell.classlink.fee.InvoiceStatus;

/** An invoice as the office sees it. month is "2026-12". */
public record InvoiceResponse(
        Long id,
        Long studentId,
        String studentCode,
        String studentName,
        Long courseId,
        String courseName,
        YearMonth month,
        BigDecimal amount,
        InvoiceStatus status,
        boolean overdue,
        String waiveReason,
        Long paymentId,
        String receiptNo) {

    public static InvoiceResponse of(FeeInvoice i, LocalDate today) {
        return new InvoiceResponse(i.getId(),
                i.getStudent().getId(), i.getStudent().getStudentCode(), i.getStudent().getFullName(),
                i.getCourse().getId(), i.getCourse().getName(),
                i.getMonth(), i.getAmount(), i.getStatus(), FeeRules.isOverdue(i, today), i.getWaiveReason(),
                i.getPayment() == null ? null : i.getPayment().getId(),
                i.getPayment() == null ? null : i.getPayment().getReceiptNo());
    }
}
