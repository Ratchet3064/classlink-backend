package me.asell.classlink.fee.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import me.asell.classlink.fee.FeeInvoice;
import me.asell.classlink.fee.Payment;
import me.asell.classlink.fee.PaymentMethod;

/** Everything printed on a receipt. */
public record ReceiptResponse(
        Long id,
        String receiptNo,
        String instituteName,
        Long studentId,
        String studentCode,
        String studentName,
        List<Line> lines,
        BigDecimal total,
        PaymentMethod method,
        LocalDateTime paidAt,
        String receivedBy) {

    public record Line(String courseName, YearMonth month, BigDecimal amount) {
    }

    public static ReceiptResponse of(Payment p, List<FeeInvoice> invoices, String instituteName) {
        return new ReceiptResponse(p.getId(), p.getReceiptNo(), instituteName,
                p.getStudent().getId(), p.getStudent().getStudentCode(), p.getStudent().getFullName(),
                invoices.stream().map(i -> new Line(i.getCourse().getName(), i.getMonth(), i.getAmount())).toList(),
                p.getTotal(), p.getMethod(), p.getPaidAt(), p.getReceivedBy().getFullName());
    }
}
