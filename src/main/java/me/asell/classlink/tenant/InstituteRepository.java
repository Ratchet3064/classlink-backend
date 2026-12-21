package me.asell.classlink.tenant;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstituteRepository extends JpaRepository<Institute, Long> {

    Optional<Institute> findBySlugAndActiveTrue(String slug);

    boolean existsBySlug(String slug);
}
