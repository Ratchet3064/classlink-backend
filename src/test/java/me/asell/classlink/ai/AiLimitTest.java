package me.asell.classlink.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.Map;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

/** At most app.ai.daily-limit AI drafts per institute per day (100 unless set otherwise). */
class AiLimitTest extends IntegrationTest {

    @Value("${app.ai.daily-limit}")
    int limit;

    @Test
    void afterTheDailyLimitTheAiIsNotAskedAndOtherInstitutesStillWork() throws Exception {
        String slug = uniqueSlug("limit");
        Institute institute = createInstitute(slug);
        Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
        Long course = createDailyCourse(slug, owner, "Physics", createUser(institute, Role.TEACHER, "t@x.lk"));
        Map<String, Object> request = Map.of("topic", "Kinematics", "questions", 3, "maxMarks", 30);

        for (int i = 0; i < limit; i++) {
            postAs(slug, owner, "/api/courses/" + course + "/paper-drafts", request).andExpect(status().isCreated());
        }
        postAs(slug, owner, "/api/courses/" + course + "/paper-drafts",
                Map.of("topic", "Never asked", "questions", 3, "maxMarks", 30))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Today's AI limit for this institute is reached. Try again tomorrow."));
        assertThat(fakeAi.lastInput()).doesNotContain("Never asked"); // the AI was not asked

        // The limit is per institute.
        String other = uniqueSlug("limit");
        Institute otherInstitute = createInstitute(other);
        Cookie otherOwner = login(other, ownerEmail(other), PASSWORD);
        Long otherCourse = createDailyCourse(other, otherOwner, "Physics",
                createUser(otherInstitute, Role.TEACHER, "t@x.lk"));
        postAs(other, otherOwner, "/api/courses/" + otherCourse + "/paper-drafts", request)
                .andExpect(status().isCreated());
    }
}
