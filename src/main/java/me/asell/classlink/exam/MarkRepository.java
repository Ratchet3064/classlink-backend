package me.asell.classlink.exam;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tenant-filtered like every repository. */
public interface MarkRepository extends JpaRepository<Mark, Long> {

    /** All marks of these papers, with the student loaded. */
    @Query("select m from Mark m join fetch m.student where m.paper.id in :paperIds")
    List<Mark> findByPaperIds(@Param("paperIds") Collection<Long> paperIds);

    boolean existsByPaperId(Long paperId);
}
