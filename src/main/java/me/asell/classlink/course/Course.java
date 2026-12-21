package me.asell.classlink.course;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.course.dto.ScheduleSlot;
import me.asell.classlink.user.AppUser;
import org.hibernate.annotations.CreationTimestamp;

/** A tuition class ("Class" in the UI). Named Course because class is a Java keyword. */
@Entity
@Table(name = "course")
public class Course extends TenantScopedEntity {

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 80)
    private String subject;

    @Column(nullable = false)
    private int grade;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id", nullable = false)
    private AppUser teacher;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hall_id")
    private Hall hall;

    @Column(name = "monthly_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal monthlyFee;

    @Column(nullable = false)
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /**
     * The weekly timetable. Saved and deleted together with the class: removing a slot from this
     * list deletes its row (orphanRemoval).
     */
    @OneToMany(mappedBy = "course", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CourseSchedule> schedules = new ArrayList<>();

    protected Course() {
        // for JPA
    }

    public Course(String name, String subject, int grade, AppUser teacher, Hall hall, BigDecimal monthlyFee) {
        change(name, subject, grade, teacher, hall, monthlyFee);
    }

    public void change(String name, String subject, int grade, AppUser teacher, Hall hall, BigDecimal monthlyFee) {
        this.name = name;
        this.subject = subject;
        this.grade = grade;
        this.teacher = teacher;
        this.hall = hall;
        this.monthlyFee = monthlyFee;
    }

    /** Replaces the whole timetable with the given slots (the form always sends all of them). */
    public void replaceSchedule(List<ScheduleSlot> slots) {
        schedules.clear();
        for (ScheduleSlot slot : slots) {
            schedules.add(new CourseSchedule(this, slot.dayOfWeek(), slot.startTime(), slot.endTime()));
        }
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getName() {
        return name;
    }

    public String getSubject() {
        return subject;
    }

    public int getGrade() {
        return grade;
    }

    public AppUser getTeacher() {
        return teacher;
    }

    public Hall getHall() {
        return hall;
    }

    public BigDecimal getMonthlyFee() {
        return monthlyFee;
    }

    public boolean isActive() {
        return active;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** Timetable slots sorted Monday to Sunday, then by start time. */
    public List<CourseSchedule> getSchedules() {
        return schedules.stream()
                .sorted(Comparator.comparing(CourseSchedule::getDayOfWeek)
                        .thenComparing(CourseSchedule::getStartTime))
                .toList();
    }
}
