package me.asell.classlink.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Every query here is automatically limited to the current institute by Hibernate @TenantId,
 * e.g. findByEmail only searches the users of the institute the request is for.
 */
public interface UserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmail(String email);

    boolean existsByEmail(String email);

    List<AppUser> findByRoleInOrderByFullNameAsc(Collection<Role> roles);

    List<AppUser> findByRoleAndActiveTrueOrderByFullNameAsc(Role role);

    /** Parent search when linking a parent to a student: by name, email or phone. Pass a page size. */
    @Query("""
            select u from AppUser u
            where u.role = me.asell.classlink.user.Role.PARENT
              and (lower(u.fullName) like lower(concat('%', :q, '%'))
                   or u.email like lower(concat('%', :q, '%'))
                   or u.phone like concat('%', :q, '%'))
            order by u.fullName
            """)
    List<AppUser> searchParents(@Param("q") String q, Pageable pageable);
}
