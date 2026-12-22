package me.asell.classlink.attendance;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tenant-filtered like every repository. */
public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Optional<Attendance> findBySessionIdAndStudentId(Long sessionId, Long studentId);

    boolean existsBySessionId(Long sessionId);

    @Query("select a from Attendance a join fetch a.student where a.session.id = :sessionId")
    List<Attendance> findBySessionWithStudent(@Param("sessionId") Long sessionId);

    /** Everything about these students, newest session first. */
    @Query("""
            select a from Attendance a join fetch a.student st join fetch a.session s join fetch s.course c
            where st.id in :studentIds
            order by st.fullName, st.id, c.name, c.id, s.date desc, s.startTime desc
            """)
    List<Attendance> findHistory(@Param("studentIds") Collection<Long> studentIds);

    /** Number of students per session and status. */
    @Query("""
            select a.session.id as sessionId, a.status as status, count(a) as students
            from Attendance a where a.session.id in :sessionIds
            group by a.session.id, a.status
            """)
    List<SessionCount> countBySession(@Param("sessionIds") Collection<Long> sessionIds);

    /** Reports: students per class, day and status, for closed sessions between two dates. */
    @Query("""
            select c.id as courseId, c.name as courseName, s.date as date, a.status as status, count(a) as students
            from Attendance a join a.session s join s.course c
            where s.status = me.asell.classlink.course.SessionStatus.CLOSED and s.date between :from and :to
            group by c.id, c.name, s.date, a.status
            """)
    List<DayCount> countClosedBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** AI facts: sessions per student, class and status, for closed sessions between two dates. */
    @Query("""
            select a.student.id as studentId, s.course.id as courseId, a.status as status, count(a) as sessions
            from Attendance a join a.session s
            where s.status = me.asell.classlink.course.SessionStatus.CLOSED and s.date between :from and :to
            group by a.student.id, s.course.id, a.status
            """)
    List<StudentCount> countClosedByStudentBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    interface StudentCount {
        Long getStudentId();

        Long getCourseId();

        AttendanceStatus getStatus();

        long getSessions();
    }

    interface DayCount {
        Long getCourseId();

        String getCourseName();

        LocalDate getDate();

        AttendanceStatus getStatus();

        long getStudents();
    }

    interface SessionCount {
        Long getSessionId();

        AttendanceStatus getStatus();

        long getStudents();
    }
}
