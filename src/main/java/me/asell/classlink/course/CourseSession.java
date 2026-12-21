package me.asell.classlink.course;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;
import me.asell.classlink.common.TenantScopedEntity;

/**
 * One real date on which a class is held, e.g. Saturday 26 December 08:00-10:00. Created from the
 * weekly timetable. scheduledDate and scheduledStart remember the timetable slot it came from.
 */
@Entity
@Table(name = "course_session")
public class CourseSession extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false, updatable = false)
    private Course course;

    @Column(name = "session_date", nullable = false)
    private LocalDate date;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hall_id")
    private Hall hall;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private SessionStatus status = SessionStatus.SCHEDULED;

    @Column(nullable = false)
    private boolean moved;

    private String note;

    @Column(name = "scheduled_date", nullable = false, updatable = false)
    private LocalDate scheduledDate;

    @Column(name = "scheduled_start", nullable = false, updatable = false)
    private LocalTime scheduledStart;

    protected CourseSession() {
        // for JPA
    }

    public CourseSession(Course course, LocalDate date, LocalTime startTime, LocalTime endTime) {
        this.course = course;
        this.date = date;
        this.startTime = startTime;
        this.endTime = endTime;
        this.hall = course.getHall();
        this.scheduledDate = date;
        this.scheduledStart = startTime;
    }

    /** The timetable or the class's hall changed: an untouched session follows it. */
    void follow(LocalTime endTime, Hall hall) {
        this.endTime = endTime;
        this.hall = hall;
    }

    void cancel(String reason) {
        this.status = SessionStatus.CANCELLED;
        this.note = reason;
    }

    void move(LocalDate date, LocalTime startTime, LocalTime endTime, Hall hall, String reason) {
        this.date = date;
        this.startTime = startTime;
        this.endTime = endTime;
        this.hall = hall;
        this.moved = true;
        this.note = reason;
    }

    public void close() {
        this.status = SessionStatus.CLOSED;
    }

    public Course getCourse() {
        return course;
    }

    public LocalDate getDate() {
        return date;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public Hall getHall() {
        return hall;
    }

    public SessionStatus getStatus() {
        return status;
    }

    public boolean isMoved() {
        return moved;
    }

    public String getNote() {
        return note;
    }

    public LocalDate getScheduledDate() {
        return scheduledDate;
    }

    public LocalTime getScheduledStart() {
        return scheduledStart;
    }
}
