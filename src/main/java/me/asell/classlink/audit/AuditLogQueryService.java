package me.asell.classlink.audit;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import me.asell.classlink.audit.dto.AuditLogResponse;
import me.asell.classlink.common.PageResponse;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the audit log for the owner. Writing is AuditService's job. */
@Service
public class AuditLogQueryService {

    private static final int PAGE_SIZE = 50;

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;

    public AuditLogQueryService(AuditLogRepository auditLogRepository, UserRepository userRepository) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> list(int page) {
        Page<AuditLog> logs = auditLogRepository.findAll(
                PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt", "id")));

        // Look up all the names on this page with one query.
        Set<Long> userIds = new HashSet<>();
        for (AuditLog log : logs) {
            if (log.getActorUserId() != null) {
                userIds.add(log.getActorUserId());
            }
            if (isAboutUser(log)) {
                userIds.add(log.getEntityId());
            }
        }
        Map<Long, String> names = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getFullName));

        return PageResponse.of(logs, log -> AuditLogResponse.of(log,
                log.getActorUserId() == null ? "System" : names.get(log.getActorUserId()),
                isAboutUser(log) ? names.get(log.getEntityId()) : null));
    }

    private static boolean isAboutUser(AuditLog log) {
        return log.getEntityType().equals("app_user");
    }
}
