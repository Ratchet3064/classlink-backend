package me.asell.classlink.audit;

import me.asell.classlink.audit.dto.AuditLogResponse;
import me.asell.classlink.common.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only on purpose: no endpoint can change or delete the audit log. */
@RestController
@RequestMapping("/api/audit-log")
public class AuditLogController {

    private final AuditLogQueryService auditLogQueryService;

    public AuditLogController(AuditLogQueryService auditLogQueryService) {
        this.auditLogQueryService = auditLogQueryService;
    }

    @GetMapping
    @PreAuthorize("hasRole('OWNER')")
    public PageResponse<AuditLogResponse> list(@RequestParam(defaultValue = "0") int page) {
        return auditLogQueryService.list(page);
    }
}
