package me.asell.classlink.tenant;

import java.util.List;
import me.asell.classlink.tenant.dto.InstituteSummary;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The platform owner's admin API, used by infra/server/admin.sh on the server.
 * Not reachable from the internet (nginx answers 404) and needs the X-Admin-Token header
 * (AdminTokenFilter gives the request the PLATFORM_ADMIN role).
 */
@RestController
@RequestMapping("/api/platform/admin/institutes")
public class PlatformAdminController {

    private final PlatformAdminService platformAdminService;

    public PlatformAdminController(PlatformAdminService platformAdminService) {
        this.platformAdminService = platformAdminService;
    }

    @GetMapping
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<InstituteSummary> list() {
        return platformAdminService.list();
    }

    @DeleteMapping("/{slug}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public void delete(@PathVariable String slug, @RequestParam String confirm) {
        platformAdminService.delete(slug, confirm);
    }
}
