package me.asell.classlink.tenant;

import me.asell.classlink.tenant.dto.InstitutePublic;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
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
}
