package me.asell.classlink.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Sessions made from the weekly timetable, and cancelling and moving them. The test class is held
 * on "weekday", which is the day after tomorrow, so its first session has never started yet.
 */
class SessionTest extends IntegrationTest {

    @Autowired
    Clock clock;

    String slug;
    Institute institute;
    Cookie staff;
    Cookie owner;
    Long teacherId;
    Long hallA;
    LocalDate first;
    Long physics;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("session");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        createUser(institute, Role.STAFF, "staff@x.lk");
        staff = login(slug, "staff@x.lk", PASSWORD);
        teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
        hallA = createHall(slug, staff, "Hall A");
        first = LocalDate.now(clock).plusDays(2);
        physics = createClass("Physics", hallA, first.getDayOfWeek(), "08:00", "10:00");
    }

    @Test
    void aNewClassGetsFourWeeksOfSessionsOnlyOnce() throws Exception {
        assertThat(datesOf(physics)).containsExactly(first.plusWeeks(3).toString(), first.plusWeeks(2).toString(),
                first.plusWeeks(1).toString(), first.toString()); // newest first
        getAs(slug, staff, "/api/sessions?date=" + first)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].courseName").value("Physics"))
                .andExpect(jsonPath("$[0].hallName").value("Hall A"))
                .andExpect(jsonPath("$[0].startTime").value("08:00"))
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"));
        generate(0);
    }

    @Test
    void movedAndCancelledSessionsAreNotCreatedAgain() throws Exception {
        move(sessionOn(slug, staff, physics, first), first.plusDays(1), "14:00", "16:00", hallA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moved").value(true))
                .andExpect(jsonPath("$.scheduledDate").value(first.toString()));
        cancel(sessionOn(slug, staff, physics, first.plusWeeks(1))).andExpect(status().isOk());

        generate(0);
        assertThat(datesOf(physics)).hasSize(4).contains(first.plusDays(1).toString())
                .doesNotContain(first.toString());
        getAs(slug, staff, "/api/sessions?date=" + first.plusWeeks(1))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));
    }

    @Test
    void changingTheTimetableOnlyChangesUntouchedSessions() throws Exception {
        move(sessionOn(slug, staff, physics, first), first.plusDays(1), "14:00", "16:00", hallA);
        cancel(sessionOn(slug, staff, physics, first.plusWeeks(1)));
        Long hallB = createHall(slug, staff, "Hall B");

        // Same slot, but longer and in another hall: the same sessions follow.
        Long third = sessionOn(slug, staff, physics, first.plusWeeks(2));
        update(physics, "Physics", hallB, first.getDayOfWeek(), "08:00", "11:00");
        getAs(slug, staff, "/api/sessions/" + third)
                .andExpect(jsonPath("$.endTime").value("11:00"))
                .andExpect(jsonPath("$.hallName").value("Hall B"));

        // Another weekday: untouched sessions are replaced, the moved and the cancelled one stay.
        LocalDate newFirst = first.plusDays(2);
        update(physics, "Physics", hallB, newFirst.getDayOfWeek(), "08:00", "10:00");
        assertThat(datesOf(physics)).containsExactlyInAnyOrder(
                first.plusDays(1).toString(), first.plusWeeks(1).toString(),
                newFirst.toString(), newFirst.plusWeeks(1).toString(),
                newFirst.plusWeeks(2).toString(), newFirst.plusWeeks(3).toString());
    }

    @Test
    void markedSessionsSurviveATimetableChange() throws Exception {
        Long daily = createDailyCourse(slug, staff, "Daily", teacherId);
        Long student = idFrom(registerStudent(slug, staff, "Kasun"), "$.id");
        enrollStudent(slug, staff, student, daily);
        Long today = sessionOn(slug, staff, daily, LocalDate.now(clock));
        scan(slug, staff, today, "TS-00001").andExpect(jsonPath("$.result").value("MARKED"));

        putAs(slug, staff, "/api/courses/" + daily + "/active", Map.of("active", false)).andExpect(status().isOk());
        getAs(slug, staff, "/api/sessions/" + today).andExpect(jsonPath("$.present").value(1));
        assertThat(datesOf(daily)).hasSize(1);
    }

    @Test
    void stoppingAClassRemovesItsComingSessionsAndRestartingBringsThemBack() throws Exception {
        putAs(slug, staff, "/api/courses/" + physics + "/active", Map.of("active", false));
        assertThat(datesOf(physics)).isEmpty();
        generate(0);
        putAs(slug, staff, "/api/courses/" + physics + "/active", Map.of("active", true));
        assertThat(datesOf(physics)).hasSize(4);
    }

    @Test
    void cancellingAndMovingNeedAReasonAndAreAudited() throws Exception {
        Long session = sessionOn(slug, staff, physics, first);
        putAs(slug, staff, "/api/sessions/" + session + "/cancel", Map.of("reason", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.reason").exists());
        putAs(slug, staff, "/api/sessions/" + session + "/move", Map.of("date", first.plusDays(1).toString(),
                "startTime", "08:00", "endTime", "10:00", "reason", "")).andExpect(status().isBadRequest());

        move(session, first.plusDays(1), "14:00", "16:00", null);
        cancel(session);
        cancel(session).andExpect(status().isConflict());
        move(session, first.plusDays(1), "14:00", "16:00", null).andExpect(status().isConflict());

        getAs(slug, owner, "/api/audit-log")
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].action").value("SESSION_CANCELLED"))
                .andExpect(jsonPath("$.items[0].reason").value("Teacher is ill"))
                .andExpect(jsonPath("$.items[1].action").value("SESSION_MOVED"))
                .andExpect(jsonPath("$.items[1].oldValue", containsString(first.toString())))
                .andExpect(jsonPath("$.items[1].newValue", containsString("14:00-16:00")));
    }

    @Test
    void aSessionCanOnlyMoveToAFreeHallInTheFuture() throws Exception {
        LocalDate next = first.plusDays(1);
        createClass("Chemistry", hallA, next.getDayOfWeek(), "08:00", "10:00");
        Long session = sessionOn(slug, staff, physics, first);

        move(session, next, "09:00", "11:00", hallA)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Chemistry")));
        move(session, next, "10:00", "12:00", hallA).andExpect(status().isOk()); // right after it is fine
        move(session, next, "10:30", "12:30", hallA).andExpect(status().isOk()); // its own old time is no clash
        move(session, LocalDate.now(clock).minusDays(1), "08:00", "10:00", null).andExpect(status().isBadRequest());
        move(session, next, "12:00", "10:00", null).andExpect(status().isBadRequest());
    }

    @Test
    void aHallWithSessionsCannotBeDeleted() throws Exception {
        Long hallB = createHall(slug, staff, "Hall B");
        move(sessionOn(slug, staff, physics, first), first, "08:00", "10:00", hallB).andExpect(status().isOk());
        deleteAs(slug, staff, "/api/halls/" + hallB).andExpect(status().isConflict());
    }

    @Test
    void studentsParentsAndTeachersSeeTheirComingSessions() throws Exception {
        Long parent = createUser(institute, Role.PARENT, "parent@x.lk");
        Long kid = idFrom(registerStudent(slug, staff, Map.of("student", studentDetails("Kid"),
                "parent", Map.of("existingParentId", parent), "login", Map.of("password", PASSWORD))), "$.id");
        enrollStudent(slug, staff, kid, physics);
        createClass("Chemistry", null, first.getDayOfWeek(), "13:00", "15:00"); // not the kid's class
        // Moved out of the 2 weeks: must still be shown, otherwise it would silently disappear.
        move(sessionOn(slug, staff, physics, first), first.plusDays(20), "08:00", "10:00", null);

        getAs(slug, login(slug, "parent@x.lk", PASSWORD), "/api/sessions/upcoming")
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].studentName").value("Kid"))
                .andExpect(jsonPath("$[1].moved").value(true))
                .andExpect(jsonPath("$[1].note").value("Hall is being painted"));
        getAs(slug, login(slug, "TS-00001", PASSWORD), "/api/sessions/upcoming")
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].studentName").doesNotExist());
        getAs(slug, login(slug, "teacher@x.lk", PASSWORD), "/api/sessions/upcoming")
                .andExpect(jsonPath("$.length()").value(4)); // both classes, 2 sessions each
    }

    @Test
    void teachersCannotCancelMoveOrCreateSessions() throws Exception {
        Cookie teacher = login(slug, "teacher@x.lk", PASSWORD);
        String session = "/api/sessions/" + sessionOn(slug, staff, physics, first);
        putAs(slug, teacher, session + "/cancel", Map.of("reason", "x")).andExpect(status().isForbidden());
        putAs(slug, teacher, session + "/move", Map.of("date", first.toString(), "startTime", "08:00",
                "endTime", "10:00", "reason", "x")).andExpect(status().isForbidden());
        postAs(slug, teacher, "/api/sessions/generate", null).andExpect(status().isForbidden());
    }

    // ---- Helpers ----

    private Map<String, Object> body(String name, Long hallId, DayOfWeek day, String start, String end) {
        Map<String, Object> body = courseBody(name, teacherId, hallId);
        body.put("schedule", List.of(Map.of("dayOfWeek", day, "startTime", start, "endTime", end)));
        return body;
    }

    private Long createClass(String name, Long hallId, DayOfWeek day, String start, String end) throws Exception {
        return idFrom(postAs(slug, staff, "/api/courses", body(name, hallId, day, start, end))
                .andExpect(status().isCreated()), "$.id");
    }

    private void update(Long id, String name, Long hallId, DayOfWeek day, String start, String end)
            throws Exception {
        putAs(slug, staff, "/api/courses/" + id, body(name, hallId, day, start, end)).andExpect(status().isOk());
    }

    private List<String> datesOf(Long courseId) throws Exception {
        return JsonPath.read(getAs(slug, staff, "/api/sessions?courseId=" + courseId)
                .andReturn().getResponse().getContentAsString(), "$[*].date");
    }

    private void generate(int expected) throws Exception {
        postAs(slug, staff, "/api/sessions/generate", null).andExpect(jsonPath("$.created").value(expected));
    }

    private ResultActions cancel(Long session) throws Exception {
        return putAs(slug, staff, "/api/sessions/" + session + "/cancel", Map.of("reason", "Teacher is ill"));
    }

    private ResultActions move(Long session, LocalDate date, String start, String end, Long hallId)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("date", date.toString());
        body.put("startTime", start);
        body.put("endTime", end);
        body.put("hallId", hallId);
        body.put("reason", "Hall is being painted");
        return putAs(slug, staff, "/api/sessions/" + session + "/move", body);
    }
}
