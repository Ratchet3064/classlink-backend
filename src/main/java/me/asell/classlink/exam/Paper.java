package me.asell.classlink.exam;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.course.Course;
import org.hibernate.annotations.CreationTimestamp;

/** One test or exam of a class. Its marks are hidden from students and parents until released. */
@Entity
@Table(name = "paper")
public class Paper extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false, updatable = false)
    private Course course;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(name = "held_on", nullable = false)
    private LocalDate heldOn;

    @Column(name = "max_marks", nullable = false)
    private int maxMarks;

    @Column(name = "released_at")
    private LocalDateTime releasedAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Paper() {
        // for JPA
    }

    public Paper(Course course, String title, LocalDate heldOn, int maxMarks, Long createdBy) {
        this.course = course;
        this.createdBy = createdBy;
        change(title, heldOn, maxMarks);
    }

    public void change(String title, LocalDate heldOn, int maxMarks) {
        this.title = title;
        this.heldOn = heldOn;
        this.maxMarks = maxMarks;
    }

    public void release(LocalDateTime now) {
        this.releasedAt = now;
    }

    public boolean isReleased() {
        return releasedAt != null;
    }

    public Course getCourse() {
        return course;
    }

    public String getTitle() {
        return title;
    }

    public LocalDate getHeldOn() {
        return heldOn;
    }

    public int getMaxMarks() {
        return maxMarks;
    }

    public LocalDateTime getReleasedAt() {
        return releasedAt;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
