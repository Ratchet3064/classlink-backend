package me.asell.classlink.exam;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tenant-filtered like every repository. */
public interface PaperRepository extends JpaRepository<Paper, Long> {

    /**
     * SELECT ... FOR UPDATE: saving marks, releasing and editing one paper happen one at a time,
     * so a release can't slip in while someone saves the grid. Call it first in the transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Paper p where p.id = :id")
    Optional<Paper> findByIdForUpdate(@Param("id") Long id);

    /** Newest first, for the class page. */
    List<Paper> findByCourseIdOrderByHeldOnDescIdDesc(Long courseId);

    /** Oldest first, for progress over time. */
    List<Paper> findByCourseIdOrderByHeldOnAscIdAsc(Long courseId);
}
