package me.asell.classlink.course;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseRepository extends JpaRepository<Course, Long> {

    List<Course> findAllByOrderByActiveDescNameAsc();

    List<Course> findByTeacherIdAndActiveTrueOrderByNameAsc(Long teacherId);

    List<Course> findByActiveTrueOrderByNameAsc();

    boolean existsByHallId(Long hallId);
}
