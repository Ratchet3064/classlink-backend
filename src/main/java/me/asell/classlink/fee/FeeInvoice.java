package me.asell.classlink.fee;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.course.Course;
import me.asell.classlink.student.Student;

/**
 * What one student owes for one class for one month. Starts UNPAID and ends PAID or WAIVED.
 * The amount is copied from the class when the invoice is created, so changing the class fee
 * later never changes old invoices.
 */
@Entity
@Table(name = "fee_invoice")
public class FeeInvoice extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false, updatable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false, updatable = false)
    private Course course;

    @Convert(converter = YearMonthConverter.class)
    @Column(nullable = false, updatable = false, length = 7)
    private YearMonth month;

    @Column(nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private InvoiceStatus status = InvoiceStatus.UNPAID;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id")
    private Payment payment;

    @Column(name = "waive_reason")
    private String waiveReason;

    /** The invoice date. Comes from the app's Clock, because the due date depends on it. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** When the "fees overdue" notice went out. NULL = not yet; it is sent only once. */
    @Column(name = "overdue_notified_at")
    private LocalDateTime overdueNotifiedAt;

    protected FeeInvoice() {
        // for JPA
    }

    public FeeInvoice(Student student, Course course, YearMonth month, LocalDateTime createdAt) {
        this.student = student;
        this.course = course;
        this.month = month;
        this.amount = course.getMonthlyFee();
        this.createdAt = createdAt;
    }

    public void markPaid(Payment payment) {
        this.status = InvoiceStatus.PAID;
        this.payment = payment;
    }

    public void waive(String reason) {
        this.status = InvoiceStatus.WAIVED;
        this.waiveReason = reason;
    }

    public void markOverdueNotified(LocalDateTime now) {
        this.overdueNotifiedAt = now;
    }

    public Student getStudent() {
        return student;
    }

    public Course getCourse() {
        return course;
    }

    public YearMonth getMonth() {
        return month;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public Payment getPayment() {
        return payment;
    }

    public String getWaiveReason() {
        return waiveReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getOverdueNotifiedAt() {
        return overdueNotifiedAt;
    }
}
