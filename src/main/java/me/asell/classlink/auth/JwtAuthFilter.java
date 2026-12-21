package me.asell.classlink.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import me.asell.classlink.common.ApiErrorWriter;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.UserRepository;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Logs the user in for this one request, from the CL_SESSION cookie.
 * Runs inside Spring Security, after TenantFilter has set the institute.
 *
 *  1. No cookie, or no institute (platform site)  -> continue as anonymous.
 *  2. Token invalid or expired                    -> continue as anonymous (protected endpoints answer 401).
 *  3. Token is for a different institute           -> 403 immediately.
 *  4. User no longer exists or is deactivated      -> continue as anonymous.
 *  5. Otherwise put a CurrentUser with the role from the database into the security context.
 *
 * Not a @Component on purpose: it is created in SecurityConfig, so Spring Boot does not also
 * register it as a normal servlet filter (which would run it twice).
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final AuthCookies authCookies;
    private final ApiErrorWriter errorWriter;

    public JwtAuthFilter(JwtService jwtService, UserRepository userRepository,
                         AuthCookies authCookies, ApiErrorWriter errorWriter) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.authCookies = authCookies;
        this.errorWriter = errorWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = authCookies.read(request);
        Long currentInstituteId = TenantContext.get();

        if (token != null && currentInstituteId != null) {
            Optional<JwtService.TokenClaims> claims = jwtService.parse(token);
            if (claims.isPresent()) {
                if (!claims.get().instituteId().equals(currentInstituteId)) {
                    errorWriter.write(response, 403, "This login belongs to a different institute");
                    return;
                }
                // Tenant-filtered: only finds the user if they belong to the current institute.
                userRepository.findById(claims.get().userId())
                        .filter(AppUser::isActive)
                        .ifPresent(this::authenticate);
            }
        }
        chain.doFilter(request, response);
    }

    private void authenticate(AppUser user) {
        CurrentUser principal = new CurrentUser(user.getId(), user.getInstituteId(), user.getRole(), user.getFullName());
        var authorities = List.of(new SimpleGrantedAuthority(user.getRole().authority()));
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
