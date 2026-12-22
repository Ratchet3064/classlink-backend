package me.asell.classlink.student;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tenant-filtered: a student code from another institute is never found here. */
public interface StudentRepository extends JpaRepository<Student, Long> {

    Optional<Student> findByStudentCode(String studentCode);

    Optional<Student> findByUserId(Long userId);

    List<Student> findByParentIdOrderByFullNameAsc(Long parentUserId);

    /** Reports: the number of active students. */
    long countByActiveTrue();

    /** Search box on the Students page: part of the name, code or phone. An empty q lists everyone. */
    @Query("""
            select s from Student s
            where lower(s.fullName) like lower(concat('%', :q, '%'))
               or lower(s.studentCode) like lower(concat('%', :q, '%'))
               or s.phone like concat('%', :q, '%')
            order by s.active desc, s.fullName asc
            """)
    Page<Student> search(@Param("q") String q, Pageable pageable);
}
