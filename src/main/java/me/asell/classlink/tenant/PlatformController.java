package me.asell.classlink.tenant;

import jakarta.validation.Valid;
import me.asell.classlink.tenant.dto.InstitutePublic;
import me.asell.classlink.tenant.dto.SignUpRequest;
import me.asell.classlink.tenant.dto.SlugCheckResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints of the platform site (classlink.asell.me). TenantFilter only allows them there. */
@RestController
@RequestMapping("/api/platform")
public class PlatformController {

    private final InstituteService instituteService;

    public PlatformController(InstituteService instituteService) {
        this.instituteService = instituteService;
    }

    @PostMapping("/institutes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("permitAll()")
    public InstitutePublic signUp(@Valid @RequestBody SignUpRequest request) {
        return InstitutePublic.of(instituteService.signUp(request));
    }

    @GetMapping("/slug-available")
    @PreAuthorize("permitAll()")
    public SlugCheckResponse slugAvailable(@RequestParam String slug) {
        return instituteService.checkSlug(slug);
    }
}
