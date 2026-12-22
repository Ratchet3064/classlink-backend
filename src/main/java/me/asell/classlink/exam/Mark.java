package me.asell.classlink.exam;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.student.Student;
import org.hibernate.annotations.UpdateTimestamp;

/** One student's mark for one paper. A student without a row did not sit the paper. */
@Entity
@Table(name = "mark")
public class Mark extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paper_id", nullable = false, updatable = false)
    private Paper paper;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false, updatable = false)
    private Student student;

    @Column(nullable = false, precision = 5, scale = 1)
    private BigDecimal score;

    @Column(length = 1000)
    private String feedback;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Mark() {
        // for JPA
    }

    public Mark(Paper paper, Student student) {
        this.paper = paper;
        this.student = student;
    }

    public void set(BigDecimal score, String feedback) {
        this.score = score;
        this.feedback = feedback;
    }

    public Paper getPaper() {
        return paper;
    }

    public Student getStudent() {
        return student;
    }

    public BigDecimal getScore() {
        return score;
    }

    public String getFeedback() {
        return feedback;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
