package me.asell.classlink.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import me.asell.classlink.common.ApiErrorWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Runs first on every request (before Spring Security) and decides which institute it is for,
 * based on the host name: royal.classlink.asell.me -> institute "royal".
 *
 * Rules for /api requests:
 *  - /api/health and /api/auth/csrf are allowed on any host, without an institute
 *    (deploy checks; the sign-up form on the platform site needs a CSRF token too).
 *  - Platform host (classlink.asell.me): only /api/platform/** (sign-up). Anything else -> 404.
 *  - Institute host: the institute must exist and be active, otherwise 404. Its id is put in
 *    TenantContext for the rest of the request. /api/platform/** is not available here.
 *  - Any other host -> 404.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TenantFilter extends OncePerRequestFilter {

    private final InstituteRepository instituteRepository;
    private final ApiErrorWriter errorWriter;
    private final String baseDomain;

    public TenantFilter(InstituteRepository instituteRepository,
                        ApiErrorWriter errorWriter,
                        @Value("${app.base-domain}") String baseDomain) {
        this.instituteRepository = instituteRepository;
        this.errorWriter = errorWriter;
        this.baseDomain = baseDomain;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/") || path.equals("/api/health") || path.equals("/api/auth/csrf")) {
            chain.doFilter(request, response);
            return;
        }

        boolean platformPath = path.startsWith("/api/platform/");
        HostParser.Host host = HostParser.parse(request.getServerName(), baseDomain);

        switch (host.kind()) {
            case PLATFORM -> {
                if (platformPath) {
                    chain.doFilter(request, response);
                } else {
                    errorWriter.write(response, 404, "Not found");
                }
            }
            case INSTITUTE -> {
                Optional<Institute> institute = instituteRepository.findBySlugAndActiveTrue(host.slug());
                if (institute.isEmpty() || platformPath) {
                    errorWriter.write(response, 404, "Institute not found");
                    return;
                }
                TenantContext.set(institute.get().getId());
                try {
                    chain.doFilter(request, response);
                } finally {
                    TenantContext.clear(); // threads are reused: never leak a tenant to the next request
                }
            }
            case UNKNOWN -> errorWriter.write(response, 404, "Unknown host");
        }
    }
}
