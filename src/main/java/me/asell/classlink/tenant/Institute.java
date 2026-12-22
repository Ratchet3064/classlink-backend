package me.asell.classlink.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.CreationTimestamp;

/** A tuition institute (a tenant). Not tenant-scoped itself, so it does not extend TenantScopedEntity. */
@Entity
@Table(name = "institute")
public class Institute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String slug;

    @Column(nullable = false, length = 120)
    private String name;

    private String address;

    private String phone;

    @Column(name = "show_rank", nullable = false)
    private boolean showRank = false;

    @Column(nullable = false)
    private boolean active = true;

    /** A public demo institute: rebuilt every night, passwords can't be changed (see demo/). */
    @Column(nullable = false)
    private boolean demo = false;

    /** Start of every student code in this institute, e.g. RC in RC-00042. */
    @Column(name = "student_code_prefix", nullable = false, length = 4)
    private String studentCodePrefix;

    /** The number the next registered student gets. Only changed through takeNextStudentNo(). */
    @Column(name = "next_student_no", nullable = false)
    private int nextStudentNo = 1;

    /** The number the next receipt gets. Only changed through takeNextReceiptNo(). */
    @Column(name = "next_receipt_no", nullable = false)
    private int nextReceiptNo = 1;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Institute() {
        // for JPA
    }

    public Institute(String slug, String name, String studentCodePrefix) {
        this.slug = slug;
        this.name = name;
        this.studentCodePrefix = studentCodePrefix;
    }

    /**
     * Returns the next student number and moves the counter on. Callers must hold a database lock
     * on this row (InstituteRepository.findByIdForUpdate) so two registrations never get the same number.
     */
    public int takeNextStudentNo() {
        return nextStudentNo++;
    }

    /** Like takeNextStudentNo(), for receipts. The same lock is needed. */
    public int takeNextReceiptNo() {
        return nextReceiptNo++;
    }

    public Long getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }

    public String getPhone() {
        return phone;
    }

    public void setShowRank(boolean showRank) {
        this.showRank = showRank;
    }

    public boolean isShowRank() {
        return showRank;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isDemo() {
        return demo;
    }

    /** Only the demo builder calls this, when it creates a demo institute. */
    public void markAsDemo() {
        this.demo = true;
    }

    /** The demo rebuild starts the numbering again (after deleting every student and payment). */
    public void resetCounters() {
        this.nextStudentNo = 1;
        this.nextReceiptNo = 1;
    }

    public String getStudentCodePrefix() {
        return studentCodePrefix;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
