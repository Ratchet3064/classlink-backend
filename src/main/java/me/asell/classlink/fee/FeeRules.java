package me.asell.classlink.fee;

import java.time.LocalDate;

/** The institute-wide fee rules, in one place. */
public final class FeeRules {

    /** Fees are normally due by this day of their month. */
    public static final int DUE_DAY = 10;

    /** ... but everyone gets at least this many days after the invoice date (for late joiners). */
    public static final int GRACE_DAYS = 7;

    private FeeRules() {
    }

    /** The last day to pay: the 10th of the month or 7 days after the invoice date, whichever is later. */
    public static LocalDate dueDate(FeeInvoice invoice) {
        LocalDate dueDay = invoice.getMonth().atDay(DUE_DAY);
        LocalDate graceEnd = invoice.getCreatedAt().toLocalDate().plusDays(GRACE_DAYS);
        return graceEnd.isAfter(dueDay) ? graceEnd : dueDay;
    }

    /** Overdue = still unpaid after the due date. Calculated when needed, never stored. */
    public static boolean isOverdue(FeeInvoice invoice, LocalDate today) {
        return invoice.getStatus() == InvoiceStatus.UNPAID && today.isAfter(dueDate(invoice));
    }
}
