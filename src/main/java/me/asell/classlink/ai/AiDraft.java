package me.asell.classlink.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.time.YearMonth;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.course.Course;
import me.asell.classlink.exam.Paper;
import me.asell.classlink.fee.YearMonthConverter;
import me.asell.classlink.student.Student;

/**
 * A text written by the AI, with exactly the facts it was given (inputSnapshot). This is the only
 * table the AI's output goes into. Students and parents only ever see an APPROVED progress summary.
 */
@Entity
@Table(name = "ai_draft")
public class AiDraft extends TenantScopedEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private AiDraftType type;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id", updatable = false)
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", updatable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_id", updatable = false)
    private Paper paper;

    @Convert(converter = YearMonthConverter.class)
    @Column(length = 7, updatable = false)
    private YearMonth month;

    @Column(nullable = false, length = 200, updatable = false)
    private String title;

    @Column(name = "input_snapshot", nullable = false, updatable = false, columnDefinition = "TEXT")
    private String inputSnapshot;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AiDraftStatus status = AiDraftStatus.DRAFT;

    /** Written in advance for the demo institute, not by the AI (see demo/DemoBuilder). */
    @Column(name = "demo_example", nullable = false, updatable = false)
    private boolean demoExample = false;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    /** Set from the app's Clock (Asia/Colombo), like every time AiDailyLimit compares it with. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    protected AiDraft() {
        // for JPA
    }

    /**
     * {@code course}, {@code student}, {@code paper} and {@code month} are null where they don't apply.
     * {@code createdAt} is {@code LocalDateTime.now(clock)}: not the JVM's own time, whose zone can differ.
     */
    public AiDraft(AiDraftType type, Course course, Student student, Paper paper, YearMonth month, String title,
                   String inputSnapshot, String content, Long createdBy, LocalDateTime createdAt) {
        this.type = type;
        this.course = course;
        this.student = student;
        this.paper = paper;
        this.month = month;
        this.title = title;
        this.inputSnapshot = inputSnapshot;
        this.content = content;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    /** Only the demo builder calls this, before saving its pre-written examples. */
    public void markAsDemoExample() {
        this.demoExample = true;
    }

    public boolean isDemoExample() {
        return demoExample;
    }

    public boolean isDraft() {
        return status == AiDraftStatus.DRAFT;
    }

    public void edit(String content) {
        this.content = content;
    }

    /** The teacher's final text is what is kept (and what a parent sees). */
    public void approve(String content, Long userId, LocalDateTime now) {
        this.content = content;
        this.status = AiDraftStatus.APPROVED;
        this.reviewedBy = userId;
        this.reviewedAt = now;
    }

    public void reject(Long userId, LocalDateTime now) {
        this.status = AiDraftStatus.REJECTED;
        this.reviewedBy = userId;
        this.reviewedAt = now;
    }

    public AiDraftType getType() {
        return type;
    }

    public Course getCourse() {
        return course;
    }

    public Student getStudent() {
        return student;
    }

    public Paper getPaper() {
        return paper;
    }

    public YearMonth getMonth() {
        return month;
    }

    public String getTitle() {
        return title;
    }

    public String getInputSnapshot() {
        return inputSnapshot;
    }

    public String getContent() {
        return content;
    }

    public AiDraftStatus getStatus() {
        return status;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public Long getReviewedBy() {
        return reviewedBy;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }
}
