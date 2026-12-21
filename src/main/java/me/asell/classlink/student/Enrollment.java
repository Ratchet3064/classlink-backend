package me.asell.classlink.student;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.course.Course;

/**
 * A student attending a class. There is at most one row per student and class: leaving sets
 * status LEFT, and joining again sets it back to ACTIVE.
 */
@Entity
@Table(name = "enrollment")
public class Enrollment extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false, updatable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false, updatable = false)
    private Course course;

    @Column(name = "enrolled_on", nullable = false)
    private LocalDate enrolledOn;

    @Column(name = "left_on")
    private LocalDate leftOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EnrollmentStatus status;

    protected Enrollment() {
        // for JPA
    }

    public Enrollment(Student student, Course course, LocalDate enrolledOn) {
        this.student = student;
        this.course = course;
        this.enrolledOn = enrolledOn;
        this.status = EnrollmentStatus.ACTIVE;
    }

    public void leave(LocalDate date) {
        this.status = EnrollmentStatus.LEFT;
        this.leftOn = date;
    }

    public void rejoin(LocalDate date) {
        this.status = EnrollmentStatus.ACTIVE;
        this.enrolledOn = date;
        this.leftOn = null;
    }

    /** Should this student be at a session on this date? Used for the door, the list and closing. */
    public boolean isExpectedOn(LocalDate date) {
        return student.isActive() && !enrolledOn.isAfter(date)
                && (status == EnrollmentStatus.ACTIVE || leftOn.isAfter(date));
    }

    public Student getStudent() {
        return student;
    }

    public Course getCourse() {
        return course;
    }

    public LocalDate getEnrolledOn() {
        return enrolledOn;
    }

    public LocalDate getLeftOn() {
        return leftOn;
    }

    public EnrollmentStatus getStatus() {
        return status;
    }
}
