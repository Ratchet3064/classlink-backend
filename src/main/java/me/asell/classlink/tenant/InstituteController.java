package me.asell.classlink.tenant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import me.asell.classlink.tenant.dto.InstitutePublic;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/institute")
public class InstituteController {

    private final InstituteService instituteService;

    public InstituteController(InstituteService instituteService) {
        this.instituteService = instituteService;
    }

    /** Name of the institute this subdomain belongs to. Public: shown on the login page. */
    @GetMapping
    @PreAuthorize("permitAll()")
    public InstitutePublic current() {
        return InstitutePublic.of(instituteService.getCurrent());
    }

    public record SettingsRequest(@NotNull Boolean showRank) {
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('OWNER')")
    public InstitutePublic updateSettings(@Valid @RequestBody SettingsRequest request) {
        return InstitutePublic.of(instituteService.updateSettings(request.showRank()));
    }
}
