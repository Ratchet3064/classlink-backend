package me.asell.classlink.exam;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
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

/** Papers, the marks grid, who may change it, the audit after release, and releasing. */
class PaperTest extends IntegrationTest {

    @Autowired
    Clock clock;

    String slug;
    Institute institute;
    Cookie owner;
    Cookie staff;
    Cookie teacher;
    Long course;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("paper");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        createUser(institute, Role.STAFF, "staff@x.lk");
        staff = login(slug, "staff@x.lk", PASSWORD);
        Long teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
        teacher = login(slug, "teacher@x.lk", PASSWORD);
        course = createCourse(slug, owner, "Physics", teacherId, null);
    }

    @Test
    void theGridListsTheStudentsExpectedOnThePapersDate() throws Exception {
        enrolled("Kasun", null);
        enrolled("Dilini", null);
        Long leaver = enrolled("Leaver", null);
        putAs(slug, owner, "/api/enrollments/" + enrollmentOf(leaver) + "/leave", null).andExpect(status().isOk());

        grid(paper(today(), 50)).andExpect(jsonPath("$.rows[*].studentName", contains("Dilini", "Kasun")));
        // Everyone joined today, so nobody should have sat yesterday's paper.
        grid(paper(today().minusDays(1), 50)).andExpect(jsonPath("$.rows.length()").value(0));
    }

    @Test
    void aBlankScoreMeansAbsentAndRemovesTheMark() throws Exception {
        Long kasun = enrolled("Kasun", null);
        Long dilini = enrolled("Dilini", null);
        Long paper = paper(today(), 50);

        save(teacher, paper, row(kasun, "42.5", " Good work "), row(dilini, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paper.sat").value(1))
                .andExpect(jsonPath("$.paper.average").value(42.5))
                .andExpect(jsonPath("$.rows[?(@.studentName == 'Kasun')].feedback").value("Good work"))
                .andExpect(jsonPath("$.rows[?(@.studentName == 'Dilini')].score").value(nullList()));

        save(teacher, paper, row(kasun, null, null)).andExpect(jsonPath("$.paper.sat").value(0));
    }

    @Test
    void wrongMarksAreRefused() throws Exception {
        Long kasun = enrolled("Kasun", null);
        Long stranger = idFrom(registerStudent(slug, owner, "Not In Class"), "$.id");
        Long paper = paper(today(), 50);

        save(teacher, paper, row(kasun, "50.5", null)).andExpect(status().isBadRequest());
        save(teacher, paper, row(kasun, "-1", null)).andExpect(status().isBadRequest());
        save(teacher, paper, row(kasun, "12.25", null)).andExpect(status().isBadRequest());
        save(teacher, paper, row(kasun, null, "Feedback without a mark")).andExpect(status().isBadRequest());
        save(teacher, paper, row(stranger, "10", null)).andExpect(status().isBadRequest());
        save(teacher, paper, row(kasun, "50", null)).andExpect(status().isOk());
        // The highest possible mark can't go below a mark already given.
        putAs(slug, teacher, "/api/papers/" + paper, paperBody(today(), 40)).andExpect(status().isBadRequest());
    }

    @Test
    void onlyTheOwnerAndTheClassesTeacherChangeMarks() throws Exception {
        Long kasun = enrolled("Kasun", null);
        Long paper = paper(today(), 50);
        createUser(institute, Role.TEACHER, "other@x.lk");
        Cookie other = login(slug, "other@x.lk", PASSWORD);

        postAs(slug, staff, "/api/courses/" + course + "/papers", paperBody(today(), 50))
                .andExpect(status().isForbidden());
        save(staff, paper, row(kasun, "10", null)).andExpect(status().isForbidden());
        grid(staff, paper).andExpect(status().isOk()); // the office may look
        grid(other, paper).andExpect(status().isForbidden());
        save(other, paper, row(kasun, "10", null)).andExpect(status().isForbidden());
        putAs(slug, other, "/api/papers/" + paper + "/release", null).andExpect(status().isForbidden());
        save(owner, paper, row(kasun, "10", null)).andExpect(status().isOk());
    }

    @Test
    void changesAreAuditedOnlyAfterRelease() throws Exception {
        Long kasun = enrolled("Kasun", null);
        Long dilini = enrolled("Dilini", null);
        Long paper = paper(today(), 50);
        save(teacher, paper, row(kasun, "40", null), row(dilini, "30", null)).andExpect(status().isOk());
        save(teacher, paper, row(kasun, "41", null)).andExpect(status().isOk());
        auditLog().andExpect(jsonPath("$.totalItems").value(0));

        putAs(slug, teacher, "/api/papers/" + paper + "/release", null).andExpect(status().isOk());
        save(teacher, paper, row(kasun, "45", "Re-marked"), row(dilini, null, null)).andExpect(status().isOk());

        auditLog().andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[*].action", contains("MARK_CHANGED", "MARK_CHANGED")))
                .andExpect(jsonPath("$.items[0].newValue").value(containsString("ABSENT")))
                .andExpect(jsonPath("$.items[1].oldValue").value(containsString("\"41\"")));
    }

    @Test
    void releasingTellsStudentsWhoSatAndTheirParents() throws Exception {
        Long kasun = enrolled("Kasun", createUser(institute, Role.PARENT, "p1@x.lk")); // TS-00001, with a login
        Long dilini = enrolled("Dilini", createUser(institute, Role.PARENT, "p2@x.lk"));
        Long paper = paper(today(), 50);
        putAs(slug, teacher, "/api/papers/" + paper + "/release", null).andExpect(status().isConflict()); // no marks
        save(teacher, paper, row(kasun, "40", null), row(dilini, null, null)).andExpect(status().isOk());

        putAs(slug, teacher, "/api/papers/" + paper + "/release", null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.released").value(true));

        notices("TS-00001").andExpect(jsonPath("$.items[0].type").value("RESULTS_RELEASED"))
                .andExpect(jsonPath("$.items[0].body").value(startsWith("Your results for")));
        notices("p1@x.lk").andExpect(jsonPath("$.items[0].body")
                .value(startsWith("Kasun's results for")));
        notices("p2@x.lk").andExpect(jsonPath("$.totalItems").value(0)); // absent: nothing to see
        putAs(slug, teacher, "/api/papers/" + paper + "/release", null).andExpect(status().isConflict());
        deleteAs(slug, teacher, "/api/papers/" + paper).andExpect(status().isConflict());
        deleteAs(slug, teacher, "/api/papers/" + paper(today(), 10)).andExpect(status().isNoContent());
    }

    // ---- Helpers ----

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** A student in the class, with their own login; parentId may be null. */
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

    private Long enrollmentOf(Long student) throws Exception {
        String json = getAs(slug, owner, "/api/students/" + student).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.enrollments[0].id")).longValue();
    }

    private static Map<String, Object> paperBody(LocalDate heldOn, int maxMarks) {
        return Map.of("title", "Unit test", "heldOn", heldOn.toString(), "maxMarks", maxMarks);
    }

    private Long paper(LocalDate heldOn, int maxMarks) throws Exception {
        return idFrom(postAs(slug, teacher, "/api/courses/" + course + "/papers", paperBody(heldOn, maxMarks))
                .andExpect(status().isCreated()), "$.id");
    }

    private ResultActions grid(Long paper) throws Exception {
        return grid(teacher, paper).andExpect(status().isOk());
    }

    private ResultActions grid(Cookie user, Long paper) throws Exception {
        return getAs(slug, user, "/api/papers/" + paper + "/marks");
    }

    private static Map<String, Object> row(Long student, String score, String feedback) {
        Map<String, Object> row = new HashMap<>();
        row.put("studentId", student);
        row.put("score", score == null ? null : new BigDecimal(score));
        row.put("feedback", feedback);
        return row;
    }

    @SafeVarargs
    private ResultActions save(Cookie user, Long paper, Map<String, Object>... rows) throws Exception {
        return putAs(slug, user, "/api/papers/" + paper + "/marks", Map.of("marks", List.of(rows)));
    }

    private ResultActions auditLog() throws Exception {
        return getAs(slug, owner, "/api/audit-log");
    }

    private ResultActions notices(String loginName) throws Exception {
        return getAs(slug, login(slug, loginName, PASSWORD), "/api/notifications");
    }

    /** jsonPath filters return a list: [null] for one missing score. */
    private static List<Object> nullList() {
        List<Object> list = new ArrayList<>();
        list.add(null);
        return list;
    }
}
