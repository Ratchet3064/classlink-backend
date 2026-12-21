package me.asell.classlink.course;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Halls and classes (courses) with their weekly timetable. */
class CourseTest extends IntegrationTest {

    String slug;
    Institute institute;
    Cookie owner;
    Long teacherId;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("course");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
    }

    @Test
    void createAndEditAClassWithItsTimetable() throws Exception {
        Long hallId = createHall(slug, owner, "Hall A");
        Long courseId = createCourse(slug, owner, "2027 A/L Combined Maths", teacherId, hallId);

        getAs(slug, owner, "/api/courses/" + courseId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teacher.id").value(teacherId))
                .andExpect(jsonPath("$.hall.name").value("Hall A"))
                .andExpect(jsonPath("$.monthlyFee").value(2500))
                .andExpect(jsonPath("$.schedule.length()").value(1))
                .andExpect(jsonPath("$.schedule[0].startTime").value("08:00"));

        // Editing sends the whole timetable: the Saturday slot is replaced by two new slots.
        Map<String, Object> body = courseBody("2027 A/L Combined Maths", teacherId, null);
        body.put("schedule", List.of(
                Map.of("dayOfWeek", "SUNDAY", "startTime", "14:00", "endTime", "16:00"),
                Map.of("dayOfWeek", "WEDNESDAY", "startTime", "15:30", "endTime", "17:30")));
        putAs(slug, owner, "/api/courses/" + courseId, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hall").doesNotExist())
                .andExpect(jsonPath("$.schedule.length()").value(2))
                .andExpect(jsonPath("$.schedule[0].dayOfWeek").value("WEDNESDAY")) // sorted Monday..Sunday
                .andExpect(jsonPath("$.schedule[1].dayOfWeek").value("SUNDAY"));
    }

    @Test
    void timetableSlotsMustEndAfterTheyStartAndAtLeastOneIsNeeded() throws Exception {
        Map<String, Object> body = courseBody("Maths", teacherId, null);
        body.put("schedule", List.of(Map.of("dayOfWeek", "MONDAY", "startTime", "10:00", "endTime", "09:00")));
        postAs(slug, owner, "/api/courses", body).andExpect(status().isBadRequest());

        body.put("schedule", List.of());
        postAs(slug, owner, "/api/courses", body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.schedule").exists());
    }

    @Test
    void theTeacherMustBeAnActiveTeacher() throws Exception {
        Long staffId = createUser(institute, Role.STAFF, "staff@x.lk");
        postAs(slug, owner, "/api/courses", courseBody("Maths", staffId, null)).andExpect(status().isBadRequest());
    }

    @Test
    void aTeacherSeesOnlyTheirOwnClassesAndCannotCreateOnes() throws Exception {
        Long otherTeacherId = createUser(institute, Role.TEACHER, "other@x.lk");
        Long mine = createCourse(slug, owner, "Mine", teacherId, null);
        Long theirs = createCourse(slug, owner, "Theirs", otherTeacherId, null);
        Cookie teacher = login(slug, "teacher@x.lk", PASSWORD);

        getAs(slug, teacher, "/api/courses")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(mine));
        getAs(slug, teacher, "/api/courses/" + mine).andExpect(status().isOk());
        getAs(slug, teacher, "/api/courses/" + theirs).andExpect(status().isForbidden());
        getAs(slug, teacher, "/api/courses/" + theirs + "/students").andExpect(status().isForbidden());
        postAs(slug, teacher, "/api/courses", courseBody("New", teacherId, null)).andExpect(status().isForbidden());
    }

    @Test
    void aHallInUseCannotBeDeleted() throws Exception {
        Long usedHall = createHall(slug, owner, "Used");
        Long freeHall = createHall(slug, owner, "Free");
        createCourse(slug, owner, "Maths", teacherId, usedHall);

        deleteAs(slug, owner, "/api/halls/" + usedHall).andExpect(status().isConflict());
        deleteAs(slug, owner, "/api/halls/" + freeHall).andExpect(status().isNoContent());
        getAs(slug, owner, "/api/halls").andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void deactivatedClassesStayListedForStaffButNotForTheTeacher() throws Exception {
        Long courseId = createCourse(slug, owner, "Old class", teacherId, null);
        putAs(slug, owner, "/api/courses/" + courseId + "/active", Map.of("active", false))
                .andExpect(jsonPath("$.active").value(false));

        getAs(slug, owner, "/api/courses").andExpect(jsonPath("$.length()").value(1));
        Cookie teacher = login(slug, "teacher@x.lk", PASSWORD);
        getAs(slug, teacher, "/api/courses").andExpect(jsonPath("$.length()").value(0));
    }
}
