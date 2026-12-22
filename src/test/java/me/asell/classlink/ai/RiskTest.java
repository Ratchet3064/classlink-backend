package me.asell.classlink.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import me.asell.classlink.ai.dto.AtRiskStudent;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * A1 at-risk students. Teacher 1 teaches Physics and Maths, teacher 2 Chemistry; all are held every day.
 * Kasun (Physics + Maths) misses both of today's sessions and scores 30 % on a Physics paper.
 * Dilini (Physics + Maths) attends both and scores 90 %. Nimal (Chemistry) misses one session.
 */
class RiskTest extends IntegrationTest {

    @Autowired
    RiskScoreService riskScoreService;

    @Autowired
    Clock clock;

    String slug;
    Institute institute;
    Cookie owner;
    LocalDate today;
    Long teacher1;
    Long teacher2;
    Long kasun;
    Long dilini;
    Long nimal;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("risk");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        today = LocalDate.now(clock);
        teacher1 = createUser(institute, Role.TEACHER, "t1@x.lk");
        teacher2 = createUser(institute, Role.TEACHER, "t2@x.lk");
        Long physics = createDailyCourse(slug, owner, "Physics", teacher1);
        Long maths = createDailyCourse(slug, owner, "Maths", teacher1);
        Long chemistry = createDailyCourse(slug, owner, "Chemistry", teacher2);
        kasun = student("Kasun Perera", physics, maths);       // TS-00001
        dilini = student("Dilini Fernando", physics, maths);   // TS-00002
        nimal = student("Nimal Silva", chemistry);             // TS-00003

        Long physicsToday = sessionOn(slug, owner, physics, today);
        Long mathsToday = sessionOn(slug, owner, maths, today);
        scan(slug, owner, physicsToday, "TS-00002").andExpect(status().isOk());
        scan(slug, owner, mathsToday, "TS-00002").andExpect(status().isOk());
        for (Long session : List.of(physicsToday, mathsToday, sessionOn(slug, owner, chemistry, today))) {
            putAs(slug, owner, "/api/sessions/" + session + "/close", null).andExpect(status().isOk());
        }

        Long paper = idFrom(postAs(slug, owner, "/api/courses/" + physics + "/papers",
                Map.of("title", "Unit test", "heldOn", today.toString(), "maxMarks", 50))
                .andExpect(status().isCreated()), "$.id");
        putAs(slug, owner, "/api/papers/" + paper + "/marks", Map.of("marks", List.of(
                Map.of("studentId", kasun, "score", BigDecimal.valueOf(15)),
                Map.of("studentId", dilini, "score", BigDecimal.valueOf(45))))).andExpect(status().isOk());
    }

    @Test
    void teachersSeeOnlyTheirOwnClassesAndNoFees() throws Exception {
        getAs(slug, owner, "/api/risk")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fullName").value("Kasun Perera"))
                .andExpect(jsonPath("$[0].score").value(5))
                .andExpect(jsonPath("$[0].courses", contains("Maths", "Physics")))
                .andExpect(jsonPath("$[0].reasons", contains(
                        "Present at 0 of 2 classes in the last 4 weeks", "Latest paper (Unit test): 30%")));
        getAs(slug, login(slug, "t1@x.lk", PASSWORD), "/api/risk")
                .andExpect(jsonPath("$[*].fullName", contains("Kasun Perera")));
        getAs(slug, login(slug, "t2@x.lk", PASSWORD), "/api/risk")
                .andExpect(jsonPath("$.length()").value(0)); // Nimal missed only one session

        // In 20 days this month's invoices are overdue: the office sees them, the teacher never does.
        LocalDate later = today.plusDays(20);
        List<AtRiskStudent> office = listOn(new CurrentUser(0L, institute.getId(), Role.STAFF, "Office"), later);
        assertThat(office).extracting(AtRiskStudent::fullName).containsExactly("Kasun Perera");
        assertThat(office.get(0).reasons()).contains("2 fees overdue");
        assertThat(office.get(0).score()).isEqualTo(7);
        // Dilini also owes two months but attends and does well: 2 points, not flagged.

        List<AtRiskStudent> teacher = listOn(new CurrentUser(teacher1, institute.getId(), Role.TEACHER, "T1"), later);
        assertThat(teacher).singleElement().satisfies(s -> {
            assertThat(s.score()).isEqualTo(5);
            assertThat(s.reasons()).noneMatch(r -> r.contains("fee"));
        });
    }

    @Test
    void theExplanationGetsOnlyTheMinimumAndIsSeenOnlyByWhoAskedForIt() throws Exception {
        postAs(slug, owner, "/api/risk/" + kasun + "/explanation", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("AI text: RISK_EXPLANATION"));

        assertThat(fakeAi.lastType()).isEqualTo(AiDraftType.RISK_EXPLANATION);
        assertThat(fakeAi.lastInstructions()).isEqualTo(Prompts.RISK_EXPLANATION);
        assertThat(fakeAi.lastInput())
                .contains("\"firstName\":\"Kasun\"", "Present at 0 of 2 classes", "Combined Maths")
                .doesNotContain("Perera", "TS-0000", "Royal College", "0771234567", "Dilini", "Nimal");

        getAs(slug, owner, "/api/risk")
                .andExpect(jsonPath("$[0].explanation.content").value("AI text: RISK_EXPLANATION"));
        createUser(institute, Role.STAFF, "staff@x.lk");
        getAs(slug, login(slug, "staff@x.lk", PASSWORD), "/api/risk")
                .andExpect(jsonPath("$[0].fullName").value("Kasun Perera"))
                .andExpect(jsonPath("$[0].explanation").isEmpty());
    }

    @Test
    void onlyFlaggedStudentsAndOnlyWhenTheAiWorks() throws Exception {
        postAs(slug, owner, "/api/risk/" + dilini + "/explanation", null).andExpect(status().isConflict());

        fakeAi.setAvailable(false);
        postAs(slug, owner, "/api/risk/" + kasun + "/explanation", null)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("The AI is not available right now. Please try again later."));
        getAs(slug, owner, "/api/risk").andExpect(status().isOk()); // the list doesn't need the AI
        getAs(slug, owner, "/api/ai/status")
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.sample").value(false));
        getAs(slug, owner, "/api/risk")
                .andExpect(jsonPath("$[0].explanation").isEmpty()); // nothing was saved
    }

    @Test
    void studentsAndParentsCannotSeeTheList() throws Exception {
        createUser(institute, Role.PARENT, "parent@x.lk");
        Cookie parent = login(slug, "parent@x.lk", PASSWORD);
        getAs(slug, parent, "/api/risk").andExpect(status().isForbidden());
        postAs(slug, parent, "/api/risk/" + kasun + "/explanation", null).andExpect(status().isForbidden());
        getAs(slug, parent, "/api/ai/status").andExpect(status().isOk());
        getAs(slug, owner, "/api/risk").andExpect(jsonPath("$[*].fullName", not(hasItem("Nimal Silva"))));
    }

    // ---- Helpers ----

    private List<AtRiskStudent> listOn(CurrentUser user, LocalDate day) {
        return TenantContext.runAs(institute.getId(), () -> riskScoreService.list(user, day));
    }

    /** With a phone number and school, so the test can check they are never sent to the AI. */
    private Long student(String name, Long... courseIds) throws Exception {
        Long id = idFrom(registerStudent(slug, owner, Map.of("student", Map.of("fullName", name, "grade", 12,
                "examYear", 2027, "school", "Royal College", "phone", "0771234567"))), "$.id");
        for (Long courseId : courseIds) {
            enrollStudent(slug, owner, id, courseId);
        }
        return id;
    }
}
