package me.asell.classlink.audit.dto;

import java.time.LocalDateTime;
import me.asell.classlink.audit.AuditLog;

/**
 * One line of the owner's audit log page. oldValue and newValue are JSON text.
 * {@code entityName} is the person's name when the change was to a user account, otherwise null.
 */
public record AuditLogResponse(
        Long id,
        LocalDateTime createdAt,
        String actorName,
        String action,
        String entityType,
        Long entityId,
        String entityName,
        String oldValue,
        String newValue,
        String reason) {

    public static AuditLogResponse of(AuditLog log, String actorName, String entityName) {
        return new AuditLogResponse(log.getId(), log.getCreatedAt(), actorName, log.getAction(),
                log.getEntityType(), log.getEntityId(), entityName, log.getOldValue(), log.getNewValue(),
                log.getReason());
    }
}
