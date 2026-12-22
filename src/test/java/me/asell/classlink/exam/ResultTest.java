package me.asell.classlink.exam;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Clock;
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

/** Who sees which results: released only for students and parents, rank only if the owner allows it. */
class ResultTest extends IntegrationTest {

    @Autowired
    Clock clock;

    String slug;
    Institute institute;
    Cookie owner;
    Cookie teacher;
    Long course;
    Long kasun; // TS-00001, parent p1@x.lk
    Long dilini; // TS-00002
    Long nimal; // TS-00003, absent from the papers
    Long released;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("result");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        Long teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
        teacher = login(slug, "teacher@x.lk", PASSWORD);
        course = createCourse(slug, owner, "Physics", teacherId, null);
        kasun = enrolled("Kasun", createUser(institute, Role.PARENT, "p1@x.lk"));
        dilini = enrolled("Dilini", null);
        nimal = enrolled("Nimal", null);

        released = paper("Unit test 1");
        saveMarks(released, kasun, "30", dilini, "40");
        putAs(slug, teacher, "/api/papers/" + released + "/release", null).andExpect(status().isOk());
        saveMarks(paper("Unit test 2"), kasun, "45", dilini, "45"); // not released
    }

    @Test
    void absentStudentsDontCountInTheAverage() throws Exception {
        getAs(slug, teacher, "/api/courses/" + course + "/papers")
                .andExpect(jsonPath("$[1].sat").value(2))
                .andExpect(jsonPath("$[1].average").value(35.0))
                .andExpect(jsonPath("$[1].highest").value(40.0))
                .andExpect(jsonPath("$[1].lowest").value(30.0));
        // Nimal was in the class, so the papers are listed for him, as absent.
        getAs(slug, teacher, "/api/courses/" + course + "/students/" + nimal + "/results")
                .andExpect(jsonPath("$.papers.length()").value(2))
                .andExpect(jsonPath("$.papers[0].score").value(nullValue()))
                .andExpect(jsonPath("$.papers[0].rank").value(nullValue()))
                .andExpect(jsonPath("$.papers[0].classAverage").value(35.0));
    }

    @Test
    void teachersSeeEveryPaperWithRanks() throws Exception {
        getAs(slug, teacher, "/api/courses/" + course + "/students/" + kasun + "/results")
                .andExpect(jsonPath("$.papers[*].title", contains("Unit test 1", "Unit test 2")))
                .andExpect(jsonPath("$.papers[0].rank").value(2))
                .andExpect(jsonPath("$.papers[0].percent").value(60.0))
                .andExpect(jsonPath("$.papers[1].rank").value(1)); // 45 and 45: both first
        getAs(slug, owner, "/api/students/" + kasun + "/results")
                .andExpect(jsonPath("$[0].papers.length()").value(2));
        getAs(slug, teacher, "/api/students/" + kasun + "/results").andExpect(status().isForbidden());
    }

    @Test
    void studentsAndParentsSeeOnlyReleasedOwnResults() throws Exception {
        Cookie student = login(slug, "TS-00001", PASSWORD);
        getAs(slug, student, "/api/results/mine")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].studentName").value("Kasun"))
                .andExpect(jsonPath("$[0].papers[*].title", contains("Unit test 1")))
                .andExpect(jsonPath("$[0].papers[0].score").value(30.0))
                .andExpect(jsonPath("$[0].papers[0].classAverage").value(35.0))
                .andExpect(jsonPath("$[0].papers[0].rank").value(nullValue())); // ranks are off by default
        getAs(slug, login(slug, "p1@x.lk", PASSWORD), "/api/results/mine")
                .andExpect(jsonPath("$[*].studentName", contains("Kasun")));
        getAs(slug, student, "/api/students/" + dilini + "/results").andExpect(status().isForbidden());
        getAs(slug, student, "/api/papers/" + released + "/marks").andExpect(status().isForbidden());
    }

    @Test
    void theOwnerDecidesWhetherStudentsSeeTheirRank() throws Exception {
        createUser(institute, Role.STAFF, "staff@x.lk");
        putAs(slug, login(slug, "staff@x.lk", PASSWORD), "/api/institute/settings", Map.of("showRank", true))
                .andExpect(status().isForbidden());

        putAs(slug, owner, "/api/institute/settings", Map.of("showRank", true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.showRank").value(true));

        getAs(slug, login(slug, "TS-00001", PASSWORD), "/api/results/mine")
                .andExpect(jsonPath("$[0].papers[0].rank").value(2));
        getAs(slug, owner, "/api/auth/me").andExpect(jsonPath("$.institute.showRank").value(true));
        getAs(slug, owner, "/api/audit-log").andExpect(jsonPath("$.items[0].action").value("SETTINGS_CHANGED"));
    }

    // ---- Helpers ----

    private Long enrolled(String name, Long parentId) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("student", studentDetails(name),
                "login", Map.of("password", PASSWORD)));
        if (parentId != null) {
            body.put("parent", Map.of("existingParentId", parentId));
        }
        Long student = idFrom(registerStudent(slug, owner, body), "$.id");
        enrollStudent(slug, owner, student, course);
        return student;
    }

    private Long paper(String title) throws Exception {
        LocalDate today = LocalDate.now(clock);
        return idFrom(postAs(slug, teacher, "/api/courses/" + course + "/papers",
                Map.of("title", title, "heldOn", today.toString(), "maxMarks", 50))
                .andExpect(status().isCreated()), "$.id");
    }

    private void saveMarks(Long paper, Long first, String firstScore, Long second, String secondScore)
            throws Exception {
        putAs(slug, teacher, "/api/papers/" + paper + "/marks", Map.of("marks", List.of(
                Map.of("studentId", first, "score", new BigDecimal(firstScore)),
                Map.of("studentId", second, "score", new BigDecimal(secondScore)))))
                .andExpect(status().isOk());
    }
}
