package me.asell.classlink.tenant;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InstituteRepository extends JpaRepository<Institute, Long> {

    Optional<Institute> findBySlugAndActiveTrue(String slug);

    boolean existsBySlug(String slug);

    /** Also inactive ones (the demo builder must never create a second institute with the same slug). */
    Optional<Institute> findBySlug(String slug);

    /** Every running institute, for jobs that do something for each of them (see FeeScheduler). */
    List<Institute> findByActiveTrue();

    /**
     * Loads the institute with SELECT ... FOR UPDATE: another transaction asking for the same row
     * waits until this one commits. Used to hand out student and receipt numbers one at a time.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Institute i where i.id = :id")
    Optional<Institute> findByIdForUpdate(@Param("id") Long id);
}
