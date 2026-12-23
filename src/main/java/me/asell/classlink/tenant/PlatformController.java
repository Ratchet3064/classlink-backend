package me.asell.classlink.tenant;

import jakarta.servlet.http.HttpServletRequest;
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
    private final SignUpRateLimit signUpRateLimit;

    public PlatformController(InstituteService instituteService, SignUpRateLimit signUpRateLimit) {
        this.instituteService = instituteService;
        this.signUpRateLimit = signUpRateLimit;
    }

    @PostMapping("/institutes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("permitAll()")
    public InstitutePublic signUp(@Valid @RequestBody SignUpRequest request, HttpServletRequest http) {
        // The visitor's IP: nginx passes it in X-Forwarded-For, and Spring (forward-headers-strategy) puts it here
        String ip = http.getRemoteAddr();
        signUpRateLimit.check(ip);
        InstitutePublic institute = InstitutePublic.of(instituteService.signUp(request));
        signUpRateLimit.record(ip);
        return institute;
    }

    @GetMapping("/slug-available")
    @PreAuthorize("permitAll()")
    public SlugCheckResponse slugAvailable(@RequestParam String slug) {
        return instituteService.checkSlug(slug);
    }
}
