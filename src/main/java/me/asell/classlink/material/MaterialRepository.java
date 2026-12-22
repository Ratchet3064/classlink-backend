package me.asell.classlink.material;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Tenant-filtered like every repository. */
public interface MaterialRepository extends JpaRepository<Material, Long> {

    List<Material> findByCourseIdOrderByIdDesc(Long courseId);

    List<Material> findByCourseIdInOrderByIdDesc(Collection<Long> courseIds);
}
