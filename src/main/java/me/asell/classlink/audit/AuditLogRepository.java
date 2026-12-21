package me.asell.classlink.audit;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Tenant-filtered like every repository. Only save() and reads are used: the log is insert-only. */
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    List<AuditLog> findByEntityTypeAndEntityIdOrderByIdAsc(String entityType, Long entityId);
}
