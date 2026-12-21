package me.asell.classlink.fee.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;
import me.asell.classlink.fee.PaymentMethod;

/** Pay these invoices of this student in full. The server adds up the total, never the browser. */
public record PaymentRequest(
        @NotNull Long studentId,
        @NotEmpty(message = "choose at least one invoice") Set<@NotNull Long> invoiceIds,
        @NotNull PaymentMethod method) {
}
