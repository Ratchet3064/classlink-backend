package me.asell.classlink.student;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    List<Enrollment> findByStudentIdOrderByStatusAscIdAsc(Long studentId);

    Optional<Enrollment> findByStudentIdAndCourseId(Long studentId, Long courseId);

    List<Enrollment> findByCourseIdAndStatusOrderByStudentFullNameAsc(Long courseId, EnrollmentStatus status);

    List<Enrollment> findByStudentIdInAndStatus(Collection<Long> studentIds, EnrollmentStatus status);
}
