package me.asell.classlink.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import me.asell.classlink.common.ApiErrorWriter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Lets the platform owner use /api/platform/admin/** with the secret from APP_ADMIN_TOKEN, sent in the
 * X-Admin-Token header (infra/server/admin.sh does this on the server). A matching token gives the
 * request the PLATFORM_ADMIN role; anything else is just not logged in, so Spring answers 401.
 * With no token configured the admin API doesn't exist (404). nginx also hides it from the internet.
 */
public class AdminTokenFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Admin-Token";
    static final String PATH = "/api/platform/admin/";

    private final byte[] token;
    private final ApiErrorWriter errorWriter;

    public AdminTokenFilter(String token, ApiErrorWriter errorWriter) {
        this.token = token == null ? new byte[0] : token.trim().getBytes(StandardCharsets.UTF_8);
        this.errorWriter = errorWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !(request.getRequestURI() + "/").startsWith(PATH);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (token.length == 0) {
            errorWriter.write(response, 404, "Not found");
            return;
        }
        String sent = request.getHeader(HEADER);
        // MessageDigest.isEqual takes the same time however many characters match (no guessing by timing)
        if (sent != null && MessageDigest.isEqual(token, sent.getBytes(StandardCharsets.UTF_8))) {
            var authentication = UsernamePasswordAuthenticationToken.authenticated("platform-admin", null,
                    List.of(new SimpleGrantedAuthority("ROLE_PLATFORM_ADMIN")));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }
        chain.doFilter(request, response);
    }
}
