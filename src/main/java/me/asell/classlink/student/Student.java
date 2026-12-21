package me.asell.classlink.student;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.user.AppUser;
import org.hibernate.annotations.CreationTimestamp;

/**
 * A student of the institute. Exists with or without a login: {@code user} is the student's own
 * login (they log in with their student code), {@code parent} is a parent's login. One parent can
 * be linked to several students (siblings).
 */
@Entity
@Table(name = "student")
public class Student extends TenantScopedEntity {

    @Column(name = "student_code", nullable = false, updatable = false, length = 20)
    private String studentCode;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Column(nullable = false)
    private int grade;

    @Column(name = "exam_year")
    private Integer examYear;

    @Column(length = 120)
    private String school;

    @Column(length = 30)
    private String phone;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_user_id")
    private AppUser parent;

    @Column(nullable = false)
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Student() {
        // for JPA
    }

    public Student(String studentCode, String fullName, int grade, Integer examYear, String school, String phone) {
        this.studentCode = studentCode;
        changeDetails(fullName, grade, examYear, school, phone);
    }

    public void changeDetails(String fullName, int grade, Integer examYear, String school, String phone) {
        this.fullName = fullName;
        this.grade = grade;
        this.examYear = examYear;
        this.school = school;
        this.phone = phone;
    }

    public void setUser(AppUser user) {
        this.user = user;
    }

    public void setParent(AppUser parent) {
        this.parent = parent;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getStudentCode() {
        return studentCode;
    }

    public String getFullName() {
        return fullName;
    }

    public int getGrade() {
        return grade;
    }

    public Integer getExamYear() {
        return examYear;
    }

    public String getSchool() {
        return school;
    }

    public String getPhone() {
        return phone;
    }

    public AppUser getUser() {
        return user;
    }

    public AppUser getParent() {
        return parent;
    }

    public boolean isActive() {
        return active;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
