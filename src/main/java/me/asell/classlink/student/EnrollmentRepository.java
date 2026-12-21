package me.asell.classlink.student;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    List<Enrollment> findByStudentIdOrderByStatusAscIdAsc(Long studentId);

    Optional<Enrollment> findByStudentIdAndCourseId(Long studentId, Long courseId);

    List<Enrollment> findByCourseIdAndStatusOrderByStudentFullNameAsc(Long courseId, EnrollmentStatus status);

    List<Enrollment> findByStudentIdInAndStatus(Collection<Long> studentIds, EnrollmentStatus status);

    /** Everyone who is or was in these classes, with the student loaded. See Enrollment.isExpectedOn. */
    @Query("select e from Enrollment e join fetch e.student where e.course.id in :courseIds")
    List<Enrollment> findWithStudentByCourseIds(@Param("courseIds") Collection<Long> courseIds);
}
