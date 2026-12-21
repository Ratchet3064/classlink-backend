package me.asell.classlink.fee;

import java.time.LocalDate;

/** The institute-wide fee rules, in one place. */
public final class FeeRules {

    /** Fees are due by this day of their month. */
    public static final int DUE_DAY = 10;

    private FeeRules() {
    }

    /** Overdue = still unpaid after the due day. Calculated when needed, never stored. */
    public static boolean isOverdue(FeeInvoice invoice, LocalDate today) {
        return invoice.getStatus() == InvoiceStatus.UNPAID
                && today.isAfter(invoice.getMonth().atDay(DUE_DAY));
    }
}
