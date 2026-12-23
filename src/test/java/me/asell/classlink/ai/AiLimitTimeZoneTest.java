package me.asell.classlink.ai;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.TimeZone;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

/**
 * The daily AI limit follows the Sri Lankan date, also on a machine whose own time zone is UTC (like
 * GitHub's runners). Between 18:30 and 24:00 UTC the two dates differ: on 2026-12-22 at 20:17 UTC it is
 * already 01:47 on the 23rd in Colombo. Drafts used to get their created_at from the JVM's own time
 * zone and "today" from the Colombo Clock, so drafts made in that window didn't count and the limit
 * never stopped anyone (the failed CI run of 2026-12-22).
 *
 * This test moves the app's Clock across both midnights with a limit of 2 drafts a day.
 */
@TestPropertySource(properties = "app.ai.daily-limit=2")
class AiLimitTimeZoneTest extends IntegrationTest {

    static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");

    /** A Clock the test can move; it replaces the app's Clock in this test's Spring context. */
    static class MovableClock extends Clock {
        volatile Instant now = Instant.parse("2026-12-22T18:00:00Z");

        @Override
        public ZoneId getZone() {
            return COLOMBO;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock();
        }
    }

    private static TimeZone originalZone;

    @BeforeAll
    static void runLikeGitHub() {
        originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @AfterAll
    static void restoreZone() {
        TimeZone.setDefault(originalZone);
    }

    @Autowired
    MovableClock clock;

    private String slug;
    private Long course;

    private Cookie owner() throws Exception {
        return login(slug, ownerEmail(slug), PASSWORD); // a new login after each move, so the token is fresh
    }

    private void at(String utc) {
        clock.now = Instant.parse(utc);
    }

    private void askAi(int expectedStatus) throws Exception {
        postAs(slug, owner(), "/api/courses/" + course + "/paper-drafts",
                Map.of("topic", "Kinematics", "questions", 3, "maxMarks", 30))
                .andExpect(status().is(expectedStatus));
    }

    private void usedToday(int used) throws Exception {
        getAs(slug, owner(), "/api/ai/status").andExpect(jsonPath("$.usedToday").value(used));
    }

    @Test
    void theLimitStartsAgainAtMidnightInColomboNotAtMidnightUtc() throws Exception {
        at("2026-12-22T18:00:00Z"); // 23:30 on the 22nd in Colombo; same date in UTC
        slug = uniqueSlug("tz");
        Institute institute = createInstitute(slug);
        course = createDailyCourse(slug, owner(), "Physics", createUser(institute, Role.TEACHER, "t@x.lk"));
        askAi(201);
        askAi(201);
        askAi(429);

        at("2026-12-22T18:31:00Z"); // 00:01 on the 23rd in Colombo, still the 22nd in UTC: a new day
        usedToday(0);
        askAi(201);
        getAs(slug, owner(), "/api/courses/" + course + "/ai-drafts?type=PAPER")
                .andExpect(jsonPath("$[0].createdAt").value("2026-12-23T00:01:00")); // Colombo time
        askAi(201);
        askAi(429);

        at("2026-12-22T20:17:00Z"); // 01:47 in Colombo: the time of the failed CI run
        usedToday(2);
        askAi(429);

        at("2026-12-23T00:01:00Z"); // midnight UTC (05:31 in Colombo) does not start a new day
        usedToday(2);
        askAi(429);

        at("2026-12-23T18:31:00Z"); // 00:01 on the 24th in Colombo: a new day
        usedToday(0);
        askAi(201);
    }
}
