package me.asell.classlink.attendance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.course.CourseSession;
import me.asell.classlink.student.Student;

/** Was this student at this session? No row means "not marked yet". */
@Entity
@Table(name = "attendance")
public class Attendance extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, updatable = false)
    private CourseSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false, updatable = false)
    private Student student;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AttendanceStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AttendanceMethod method;

    @Column(name = "marked_at", nullable = false)
    private LocalDateTime markedAt;

    /** Id of the user who marked it; null = the nightly job. */
    @Column(name = "marked_by")
    private Long markedBy;

    protected Attendance() {
        // for JPA
    }

    public Attendance(CourseSession session, Student student) {
        this.session = session;
        this.student = student;
    }

    public void mark(AttendanceStatus status, AttendanceMethod method, LocalDateTime at, Long userId) {
        this.status = status;
        this.method = method;
        this.markedAt = at;
        this.markedBy = userId;
    }

    public CourseSession getSession() {
        return session;
    }

    public Student getStudent() {
        return student;
    }

    public AttendanceStatus getStatus() {
        return status;
    }

    public AttendanceMethod getMethod() {
        return method;
    }

    public LocalDateTime getMarkedAt() {
        return markedAt;
    }

    public Long getMarkedBy() {
        return markedBy;
    }
}
