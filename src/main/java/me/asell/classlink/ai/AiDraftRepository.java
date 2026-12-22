package me.asell.classlink.ai;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tenant-filtered like every repository. */
public interface AiDraftRepository extends JpaRepository<AiDraft, Long> {

    /** SELECT ... FOR UPDATE: two clicks on Approve can't both notify the parent. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from AiDraft d where d.id = :id")
    Optional<AiDraft> findByIdForUpdate(@Param("id") Long id);

    /** A class's drafts of one type, newest first. {@code month} null = every month. */
    @Query("""
            select d from AiDraft d left join fetch d.student
            where d.course.id = :courseId and d.type = :type and (:month is null or d.month = :month)
            order by d.id desc
            """)
    List<AiDraft> findForCourse(@Param("courseId") Long courseId, @Param("type") AiDraftType type,
                                @Param("month") YearMonth month);

    /** Is there a summary for this student, class and month that isn't rejected? */
    boolean existsByTypeAndCourseIdAndStudentIdAndMonthAndStatusIn(
            AiDraftType type, Long courseId, Long studentId, YearMonth month, Collection<AiDraftStatus> statuses);

    /** At-risk explanations this user asked for, about these students, newest first. */
    List<AiDraft> findByTypeAndCreatedByAndStudentIdInOrderByIdDesc(AiDraftType type, Long createdBy,
                                                                   Collection<Long> studentIds);

    /** Approved summaries of one student in one class, newest month first (My results). */
    List<AiDraft> findByTypeAndStatusAndStudentIdAndCourseIdOrderByMonthDesc(
            AiDraftType type, AiDraftStatus status, Long studentId, Long courseId);

    /** AI drafts saved since this moment, of every type, not counting the demo's examples (the daily AI limit). */
    long countByCreatedAtGreaterThanEqualAndDemoExampleFalse(LocalDateTime since);
}
