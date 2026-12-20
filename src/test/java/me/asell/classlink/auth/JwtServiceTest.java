package me.asell.classlink.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import me.asell.classlink.user.AppUser;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(
            "a-test-secret-that-is-at-least-32-bytes-long".getBytes());
    private static final String OTHER_SECRET = Base64.getEncoder().encodeToString(
            "another-test-secret-also-32-bytes-or-longer!".getBytes());

    private final Instant now = Instant.parse("2026-12-21T08:00:00Z");
    private final JwtService jwtService = new JwtService(SECRET, Clock.fixed(now, ZoneOffset.UTC));

    private static AppUser user(long id, long instituteId) {
        AppUser user = mock(AppUser.class);
        when(user.getId()).thenReturn(id);
        when(user.getInstituteId()).thenReturn(instituteId);
        return user;
    }

    @Test
    void tokenRoundTrip() {
        String token = jwtService.createToken(user(12, 3));

        assertThat(jwtService.parse(token)).contains(new JwtService.TokenClaims(12L, 3L));
    }

    @Test
    void expiredTokenIsRejected() {
        String token = jwtService.createToken(user(12, 3));
        Clock later = Clock.fixed(now.plus(JwtService.TOKEN_LIFETIME).plus(Duration.ofMinutes(1)), ZoneOffset.UTC);

        assertThat(new JwtService(SECRET, later).parse(token)).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = new JwtService(OTHER_SECRET, Clock.fixed(now, ZoneOffset.UTC)).createToken(user(12, 3));

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwtService.createToken(user(12, 3));
        String[] parts = token.split("\\.");
        // Swap in a payload claiming institute 4, keep the original signature
        String fakePayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"12\",\"instituteId\":4,\"exp\":9999999999}".getBytes());

        assertThat(jwtService.parse(parts[0] + "." + fakePayload + "." + parts[2])).isEmpty();
        assertThat(jwtService.parse("not-a-token")).isEmpty();
    }

    @Test
    void refusesToStartWithoutAStrongSecret() {
        Clock clock = Clock.systemUTC();
        assertThatThrownBy(() -> new JwtService("", clock)).isInstanceOf(IllegalStateException.class);
        String shortSecret = Base64.getEncoder().encodeToString("too-short".getBytes());
        assertThatThrownBy(() -> new JwtService(shortSecret, clock)).isInstanceOf(IllegalStateException.class);
    }
}
