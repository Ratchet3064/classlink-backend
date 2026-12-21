package me.asell.classlink.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Every query here is automatically limited to the current institute by Hibernate @TenantId,
 * e.g. findByEmail only searches the users of the institute the request is for.
 */
public interface UserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmail(String email);

    boolean existsByEmail(String email);
}
