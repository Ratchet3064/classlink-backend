package me.asell.classlink.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * The login cookie CL_SESSION:
 *  - HttpOnly: JavaScript cannot read it (protects the token from XSS).
 *  - Secure:   only sent over HTTPS (switched off in local dev over http).
 *  - SameSite=Lax: not sent with cross-site POSTs (helps against CSRF).
 *  - No Domain attribute: the browser only sends it back to the exact host that set it,
 *    so royal.classlink.asell.me's cookie never goes to nalanda.classlink.asell.me.
 */
@Component
public class AuthCookies {

    public static final String NAME = "CL_SESSION";

    private final boolean secure;

    public AuthCookies(@Value("${app.cookie-secure}") boolean secure) {
        this.secure = secure;
    }

    public ResponseCookie create(String token) {
        return build(token, JwtService.TOKEN_LIFETIME);
    }

    /** A cookie with the same name and Max-Age 0 tells the browser to delete it. */
    public ResponseCookie clear() {
        return build("", Duration.ZERO);
    }

    public String read(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, NAME);
        return cookie != null ? cookie.getValue() : null;
    }

    private ResponseCookie build(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
    }
}
