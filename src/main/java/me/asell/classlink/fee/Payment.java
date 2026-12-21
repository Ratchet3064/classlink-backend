package me.asell.classlink.fee;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.student.Student;
import me.asell.classlink.user.AppUser;

/** Money received at the counter = one receipt. Pays one or more invoices of one student. Never changed. */
@Entity
@Table(name = "payment")
public class Payment extends TenantScopedEntity {

    @Column(name = "receipt_no", nullable = false, updatable = false, length = 20)
    private String receiptNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false, updatable = false)
    private Student student;

    @Column(nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private PaymentMethod method;

    @Column(name = "paid_at", nullable = false, updatable = false)
    private LocalDateTime paidAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "received_by", nullable = false, updatable = false)
    private AppUser receivedBy;

    protected Payment() {
        // for JPA
    }

    public Payment(String receiptNo, Student student, BigDecimal total, PaymentMethod method,
                   LocalDateTime paidAt, AppUser receivedBy) {
        this.receiptNo = receiptNo;
        this.student = student;
        this.total = total;
        this.method = method;
        this.paidAt = paidAt;
        this.receivedBy = receivedBy;
    }

    public String getReceiptNo() {
        return receiptNo;
    }

    public Student getStudent() {
        return student;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public PaymentMethod getMethod() {
        return method;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public AppUser getReceivedBy() {
        return receivedBy;
    }
}
