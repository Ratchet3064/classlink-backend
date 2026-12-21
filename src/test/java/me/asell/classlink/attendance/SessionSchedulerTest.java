package me.asell.classlink.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import me.asell.classlink.course.CourseSession;
import me.asell.classlink.course.CourseSessionRepository;
import me.asell.classlink.course.SessionGenerator;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteRepository;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The nightly job, run as if it were already tomorrow. */
class SessionSchedulerTest extends IntegrationTest {

    @Autowired
    InstituteRepository instituteRepository;

    @Autowired
    AttendanceService attendanceService;

    @Autowired
    SessionGenerator sessionGenerator;

    @Autowired
    CourseSessionRepository sessionRepository;

    @Autowired
    Clock clock;

    @Test
    void closesUsedSessionsAndCreatesNewOnesInEveryInstitute() throws Exception {
        LocalDate today = LocalDate.now(clock);
        LocalDate tomorrow = today.plusDays(1);
        SessionScheduler scheduler = new SessionScheduler(instituteRepository, attendanceService, sessionGenerator,
                Clock.fixed(tomorrow.atTime(0, 30).atZone(clock.getZone()).toInstant(), clock.getZone()));
        Data a = instituteWithTwoClasses("night-a");
        Data b = instituteWithTwoClasses("night-b");

        scheduler.closeAndCreateSessions();
        scheduler.closeAndCreateSessions(); // running it twice changes nothing more

        for (Data data : List.of(a, b)) {
            // One of the two students was scanned: closed, the other is absent.
            getAs(data.slug, data.owner, "/api/sessions/" + data.usedSession)
                    .andExpect(jsonPath("$.status").value("CLOSED"))
                    .andExpect(jsonPath("$.present").value(1))
                    .andExpect(jsonPath("$.marked").value(2));
            // Nobody was scanned: stays open, nobody is reported absent.
            getAs(data.slug, data.owner, "/api/sessions/" + data.unusedSession)
                    .andExpect(jsonPath("$.status").value("SCHEDULED"))
                    .andExpect(jsonPath("$.marked").value(0));

            List<CourseSession> sessions = TenantContext.runAs(data.institute.getId(), sessionRepository::findAll);
            assertThat(sessions).hasSize(2 * (SessionGenerator.DAYS_AHEAD + 1)) // one new day per class
                    .allMatch(s -> s.getInstituteId().equals(data.institute.getId()));
        }
        assertThat(TenantContext.get()).isNull();
    }

    private Data instituteWithTwoClasses(String prefix) throws Exception {
        String slug = uniqueSlug(prefix);
        Institute institute = createInstitute(slug);
        Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
        Long teacher = createUser(institute, Role.TEACHER, "teacher@x.lk");
        Long used = createDailyCourse(slug, owner, "Used", teacher);
        Long unused = createDailyCourse(slug, owner, "Unused", teacher);
        for (String name : List.of("Kid One", "Kid Two")) {
            Long kid = idFrom(registerStudent(slug, owner, name), "$.id");
            enrollStudent(slug, owner, kid, used);
            enrollStudent(slug, owner, kid, unused);
        }
        LocalDate today = LocalDate.now(clock);
        Long usedSession = sessionOn(slug, owner, used, today);
        scan(slug, owner, usedSession, "TS-00001").andExpect(jsonPath("$.result").value("MARKED"));
        return new Data(slug, institute, owner, usedSession, sessionOn(slug, owner, unused, today));
    }

    private record Data(String slug, Institute institute, Cookie owner, Long usedSession, Long unusedSession) {
    }
}
