package me.asell.classlink.tenant;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import me.asell.classlink.common.TooManyRequestsException;
import org.junit.jupiter.api.Test;

/** Plain unit test with a clock the test moves forward. */
class SignUpRateLimitTest {

    private Instant now = Instant.parse("2026-12-23T04:00:00Z");

    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };

    private final SignUpRateLimit limit = new SignUpRateLimit(3, clock);

    private void signUp(String ip) {
        limit.check(ip);
        limit.record(ip);
    }

    @Test
    void fourthSignUpFromOneIpIsRefused() {
        signUp("203.0.113.5");
        signUp("203.0.113.5");
        signUp("203.0.113.5");

        assertThatThrownBy(() -> limit.check("203.0.113.5"))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("Too many institutes");
    }

    @Test
    void otherIpsAreNotAffected() {
        signUp("203.0.113.5");
        signUp("203.0.113.5");
        signUp("203.0.113.5");

        assertThatCode(() -> limit.check("198.51.100.7")).doesNotThrowAnyException();
    }

    @Test
    void allowedAgainWhenTheOldestSignUpIsMoreThan24HoursOld() {
        signUp("203.0.113.5");
        now = now.plus(Duration.ofHours(1));
        signUp("203.0.113.5");
        signUp("203.0.113.5");

        now = now.plus(Duration.ofHours(23));          // exactly 24 hours after the first one
        assertThatCode(() -> limit.check("203.0.113.5")).doesNotThrowAnyException();

        signUp("203.0.113.5");                          // and now full again
        assertThatThrownBy(() -> limit.check("203.0.113.5")).isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void onlyRecordedSignUpsCount() {
        // check() alone (e.g. the sign-up then failed on a taken address) uses nothing up
        for (int i = 0; i < 10; i++) {
            limit.check("203.0.113.5");
        }
        assertThatCode(() -> limit.check("203.0.113.5")).doesNotThrowAnyException();
    }
}
