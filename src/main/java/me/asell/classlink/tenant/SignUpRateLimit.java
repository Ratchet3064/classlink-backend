package me.asell.classlink.tenant;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import me.asell.classlink.common.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * At most {@code app.signup-limit-per-day} new institutes per IP address in any 24 hours, so nobody can
 * fill the platform with junk institutes. Generous on purpose: many Sri Lankan users share one public IP
 * (mobile carriers), and a room of people on one Wi-Fi shares one too.
 * Kept in memory: a restart forgets the counts, which is fine for this purpose. nginx has a second,
 * per-minute limit in front of it.
 */
@Component
public class SignUpRateLimit {

    private static final Duration WINDOW = Duration.ofHours(24);

    private final int limit;
    private final Clock clock;
    /** IP address -> times of its successful sign-ups in the last 24 hours, oldest first. */
    private final Map<String, Deque<Instant>> signUpsByIp = new HashMap<>();

    public SignUpRateLimit(@Value("${app.signup-limit-per-day:10}") int limit, Clock clock) {
        this.limit = limit;
        this.clock = clock;
    }

    /** Throws (429) when this IP already registered the maximum number of institutes in the last 24 hours. */
    public synchronized void check(String ip) {
        removeOld();
        Deque<Instant> times = signUpsByIp.get(ip);
        if (times != null && times.size() >= limit) {
            throw new TooManyRequestsException(
                    "Too many institutes were registered from your network today. Please try again tomorrow.");
        }
    }

    /** Counts a successful sign-up (failed ones, e.g. a taken address, don't count). */
    public synchronized void record(String ip) {
        removeOld();
        signUpsByIp.computeIfAbsent(ip, key -> new ArrayDeque<>()).addLast(clock.instant());
    }

    /** Forgets sign-ups older than 24 hours, and IPs with none left, so the map stays small. */
    private void removeOld() {
        Instant cutoff = clock.instant().minus(WINDOW);
        for (Deque<Instant> times : signUpsByIp.values()) {
            while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
                times.pollFirst();
            }
        }
        signUpsByIp.values().removeIf(Deque::isEmpty);
    }
}
