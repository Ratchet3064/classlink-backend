package me.asell.classlink.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import me.asell.classlink.auth.CurrentUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the audit log. Call it from a service, inside the same transaction as the change, e.g.
 * <pre>
 * auditService.record("USER_DEACTIVATED", "app_user", user.getId(),
 *         Map.of("active", true), Map.of("active", false), null);
 * </pre>
 * The actor is the logged-in user of the current request.
 */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(String action, String entityType, Long entityId,
                       Object oldValue, Object newValue, String reason) {
        auditLogRepository.save(new AuditLog(currentUserId(), action, entityType, entityId,
                toJson(oldValue), toJson(newValue), reason));
    }

    private Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CurrentUser user) {
            return user.id();
        }
        return null; // done by the system, not by a person
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Audit value cannot be written as JSON", e);
        }
    }
}
