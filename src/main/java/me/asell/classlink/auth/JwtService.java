package me.asell.classlink.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import me.asell.classlink.user.AppUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Creates and checks the login token (a JWT signed with HMAC-SHA; jjwt picks HS256/384/512
 * from the key length, so a 48-byte secret gives HS384).
 *
 * The token says "user 12 of institute 3, valid until 18:00". It is signed with JWT_SECRET,
 * so nobody can change it without the server noticing. It is stored in the httpOnly
 * CL_SESSION cookie, so JavaScript in the browser can never read it.
 */
@Service
public class JwtService {

    public static final Duration TOKEN_LIFETIME = Duration.ofHours(8);
    private static final String INSTITUTE_ID = "instituteId";

    private final SecretKey key;
    private final Clock clock;

    public JwtService(@Value("${app.jwt-secret}") String base64Secret, Clock clock) {
        if (base64Secret == null || base64Secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET is not set. Generate one with: openssl rand -base64 48");
        }
        byte[] bytes = Decoders.BASE64.decode(base64Secret);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes (base64). Use: openssl rand -base64 48");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.clock = clock;
    }

    public String createToken(AppUser user) {
        Instant now = clock.instant();
        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim(INSTITUTE_ID, user.getInstituteId())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(TOKEN_LIFETIME)))
                .signWith(key)
                .compact();
    }

    /** Returns the claims if the token is genuine and not expired, otherwise empty. */
    public Optional<TokenClaims> parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Long userId = Long.valueOf(claims.getSubject());
            Long instituteId = ((Number) claims.get(INSTITUTE_ID)).longValue();
            return Optional.of(new TokenClaims(userId, instituteId));
        } catch (JwtException | IllegalArgumentException | NullPointerException | ClassCastException e) {
            // Bad signature, expired, malformed or missing claims: treat as "not logged in".
            return Optional.empty();
        }
    }

    public record TokenClaims(Long userId, Long instituteId) {
    }
}
