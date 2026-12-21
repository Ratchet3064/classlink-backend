package me.asell.classlink.course;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tenant-filtered like every repository. */
public interface CourseSessionRepository extends JpaRepository<CourseSession, Long> {

    /**
     * Loads the session with SELECT ... FOR UPDATE, so marking, closing, cancelling and moving one
     * session happen one at a time. Call it before reading anything else about the session.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CourseSession s where s.id = :id")
    Optional<CourseSession> findByIdForUpdate(@Param("id") Long id);

    /** All sessions that came from the class's timetable slots on or after the date, moved or not. */
    List<CourseSession> findByCourseIdAndScheduledDateGreaterThanEqual(Long courseId, LocalDate from);

    /** Which of these sessions already have attendance marks. */
    @Query("select distinct a.session.id from Attendance a where a.session.id in :ids")
    List<Long> findIdsWithMarks(@Param("ids") Collection<Long> ids);

    /** A day's sessions; teacherId null = every teacher's. */
    @Query("""
            select s from CourseSession s join fetch s.course c
            where s.date = :date and (:teacherId is null or c.teacher.id = :teacherId)
            order by s.startTime, c.name, s.id
            """)
    List<CourseSession> findByDate(@Param("date") LocalDate date, @Param("teacherId") Long teacherId);

    List<CourseSession> findByCourseIdOrderByDateDescStartTimeDesc(Long courseId);

    List<CourseSession> findByHallIdAndDate(Long hallId, LocalDate date);

    boolean existsByHallId(Long hallId);

    /**
     * What happens in these classes between two dates. A session moved out of the period is
     * included too, otherwise it would just silently disappear from the student's list.
     */
    @Query("""
            select s from CourseSession s join fetch s.course c
            where c.id in :courseIds
              and (s.date between :from and :to or (s.moved = true and s.scheduledDate between :from and :to))
            order by s.date, s.startTime, c.name
            """)
    List<CourseSession> findUpcoming(@Param("courseIds") Collection<Long> courseIds,
                                     @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Past sessions that were used (someone is marked) but never closed. */
    @Query("""
            select s.id from CourseSession s
            where s.status = me.asell.classlink.course.SessionStatus.SCHEDULED and s.date < :today
              and exists (select a.id from Attendance a where a.session = s)
            """)
    List<Long> findForgotten(@Param("today") LocalDate today);
}
