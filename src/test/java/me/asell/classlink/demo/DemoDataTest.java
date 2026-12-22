package me.asell.classlink.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import me.asell.classlink.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The public demo institutes. They are built once for this class (a build takes a few seconds), as
 * the nightly job would at 03:00 today. Tests that change data rebuild afterwards.
 */
class DemoDataTest extends IntegrationTest {

    private static final String VERTEX = DemoDataService.VERTEX_SLUG;
    private static final String PRISM = DemoDataService.PRISM_SLUG;
    private static final String PASSWORD = DemoLogins.PASSWORD;
    private static boolean built;

    @Autowired
    DemoDataService demoDataService;

    @Autowired
    Clock clock;

    LocalDateTime threeAm;

    @BeforeEach
    void buildOnce() {
        threeAm = LocalDateTime.now(clock).toLocalDate().atTime(LocalTime.of(3, 0));
        if (!built) {
            demoDataService.rebuildAll(threeAm);
            built = true;
        }
    }

    @Test
    void everyDemoLoginWorksAndSeesRealisticData() throws Exception {
        for (DemoLogins.Login demo : DemoLogins.forSlug(VERTEX)) {
            Cookie session = login(VERTEX, demo.login(), PASSWORD);
            getAs(VERTEX, session, "/api/auth/me").andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value(demo.role()));
        }
        for (DemoLogins.Login demo : DemoLogins.forSlug(PRISM)) {
            login(PRISM, demo.login(), PASSWORD);
        }

        Cookie owner = login(VERTEX, "owner@vertex.example", PASSWORD);
        String dashboard = getAs(VERTEX, owner, "/api/reports/dashboard").andExpect(status().isOk())
                .andExpect(jsonPath("$.headline.activeStudents").value(92))
                .andReturn().getResponse().getContentAsString();
        // Cash came in during each of the last 4 months (the history is 16 weeks).
        List<Number> totals = JsonPath.read(dashboard, "$.income.totals");
        totals.subList(totals.size() - 4, totals.size() - 1)
                .forEach(total -> assertThat(new BigDecimal(total.toString())).isPositive());
        assertThat(JsonPath.<List<?>>read(dashboard, "$.results")).hasSize(6);

        // The rules flag a handful of students: enough to show, not half the institute.
        Cookie teacher = login(VERTEX, "teacher@vertex.example", PASSWORD);
        String risk = getAs(VERTEX, owner, "/api/risk").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<?>>read(risk, "$")).hasSizeBetween(3, 15);
        getAs(VERTEX, teacher, "/api/risk").andExpect(status().isOk());

        // The parent has two children: student 1 (Grade 12: two classes) and student 2 (Grade 10: one).
        Cookie parent = login(VERTEX, "parent@vertex.example", PASSWORD);
        getAs(VERTEX, parent, "/api/results/mine").andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].papers.length()", greaterThan(0)));
        getAs(VERTEX, parent, "/api/notifications/unread-count").andExpect(status().isOk());

        // Today has sessions (every day of the week has a class), still open for the door screen.
        String today = threeAm.toLocalDate().toString();
        getAs(VERTEX, owner, "/api/sessions?date=" + today).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", greaterThan(0)))
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"));

        // The audit log shows the office's changes and the owner's waiver.
        String audit = getAs(VERTEX, owner, "/api/audit-log?page=0").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(audit).contains("SESSION_CANCELLED", "SESSION_MOVED", "FEE_WAIVED");
    }

    @Test
    void theLoginPageGetsTheDemoLoginsOnlyForDemoInstitutes() throws Exception {
        getAs(VERTEX, null, "/api/institute").andExpect(status().isOk())
                .andExpect(jsonPath("$.demo", is(true)))
                .andExpect(jsonPath("$.demoLogins", hasSize(5)))
                .andExpect(jsonPath("$.demoPassword").value(PASSWORD));

        String slug = uniqueSlug("normal");
        createInstitute(slug);
        getAs(slug, null, "/api/institute").andExpect(status().isOk())
                .andExpect(jsonPath("$.demo", is(false)))
                .andExpect(jsonPath("$.demoLogins", hasSize(0)))
                .andExpect(jsonPath("$.demoPassword").doesNotExist());
    }

    @Test
    void demoAccountsCannotBeLockedOut() throws Exception {
        Cookie owner = login(VERTEX, "owner@vertex.example", PASSWORD);
        putAs(VERTEX, owner, "/api/auth/password", Map.of("currentPassword", PASSWORD, "newPassword", "something-else"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Not possible in the demo institute"));

        String staff = getAs(VERTEX, owner, "/api/users").andReturn().getResponse().getContentAsString();
        Number teacherId = JsonPath.<List<Number>>read(staff, "$[?(@.email == 'teacher@vertex.example')].id").get(0);
        putAs(VERTEX, owner, "/api/users/" + teacherId + "/password", Map.of("newPassword", "something-else"))
                .andExpect(status().isConflict());
        putAs(VERTEX, owner, "/api/users/" + teacherId + "/active", Map.of("active", false))
                .andExpect(status().isConflict());
        login(VERTEX, "teacher@vertex.example", PASSWORD);

        // A normal institute's owner still changes their password.
        String slug = uniqueSlug("normal");
        createInstitute(slug);
        Cookie normalOwner = login(slug, ownerEmail(slug), IntegrationTest.PASSWORD);
        putAs(slug, normalOwner, "/api/auth/password",
                Map.of("currentPassword", IntegrationTest.PASSWORD, "newPassword", "a-new-password"))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void rebuildingUndoesChangesAndNeverTouchesOtherInstitutes() throws Exception {
        String slug = uniqueSlug("normal");
        createInstitute(slug);
        Cookie normalOwner = login(slug, ownerEmail(slug), IntegrationTest.PASSWORD);
        Long normalStudent = idFrom(registerStudent(slug, normalOwner, "Nimal Silva"), "$.id");

        // A visitor registers a student in the demo.
        Cookie owner = login(VERTEX, "owner@vertex.example", PASSWORD);
        String classes = getAs(VERTEX, owner, "/api/courses").andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<?>>read(classes, "$")).hasSize(6);
        registerStudent(VERTEX, owner, "Visitor Test Student").andExpect(status().isCreated());

        // Built late in the evening this time (like a first start at night): today still has its sessions.
        demoDataService.rebuildAll(threeAm.withHour(23));

        owner = login(VERTEX, "owner@vertex.example", PASSWORD);
        getAs(VERTEX, owner, "/api/sessions?date=" + threeAm.toLocalDate())
                .andExpect(jsonPath("$.length()", greaterThan(0)));
        getAs(VERTEX, owner, "/api/reports/dashboard")
                .andExpect(jsonPath("$.headline.activeStudents").value(92));
        getAs(VERTEX, owner, "/api/students?q=Visitor&page=0").andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
        // Student numbering starts again, so the demo student login is still VA-00001.
        login(VERTEX, "VA-00001", PASSWORD);

        // The normal institute's student is untouched, and invisible to the demo owner.
        getAs(slug, normalOwner, "/api/students/" + normalStudent).andExpect(status().isOk());
        getAs(VERTEX, owner, "/api/students/" + normalStudent).andExpect(status().isNotFound());
    }
}
