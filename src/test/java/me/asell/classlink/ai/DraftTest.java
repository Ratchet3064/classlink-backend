package me.asell.classlink.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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

/**
 * A3 feedback and paper drafts. Teacher 1's Physics class has two papers of 50 marks, both today:
 * "Term test" (Kasun 30) and then "Unit test" (Kasun 20, Dilini 40).
 */
class DraftTest extends IntegrationTest {

    @Autowired
    Clock clock;

    String slug;
    Institute institute;
    Cookie owner;
    Cookie teacher1;
    LocalDate today;
    Long physics;
    Long kasun;
    Long dilini;
    Long termTest;
    Long unitTest;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("draft");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        today = LocalDate.now(clock);
        Long t1 = createUser(institute, Role.TEACHER, "t1@x.lk");
        createUser(institute, Role.TEACHER, "t2@x.lk");
        teacher1 = login(slug, "t1@x.lk", PASSWORD);
        physics = createDailyCourse(slug, owner, "Physics", t1);
        kasun = idFrom(registerStudent(slug, owner, "Kasun Perera"), "$.id");
        dilini = idFrom(registerStudent(slug, owner, "Dilini Fernando"), "$.id");
        enrollStudent(slug, owner, kasun, physics);
        enrollStudent(slug, owner, dilini, physics);
        termTest = paper("Term test");
        saveMarks(termTest, List.of(mark(kasun, 30)));
        unitTest = paper("Unit test");
        saveMarks(unitTest, List.of(mark(kasun, 20), mark(dilini, 40)));
    }

    @Test
    void feedbackIsASuggestionTheTeacherCopiesThemselves() throws Exception {
        Long draft = idFrom(postAs(slug, teacher1, feedbackPath(unitTest, kasun), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("FEEDBACK"))
                .andExpect(jsonPath("$.paperId").value(unitTest))
                .andExpect(jsonPath("$.input.percent").value(40.0))
                .andExpect(jsonPath("$.input.classAveragePercent").value(60.0))
                .andExpect(jsonPath("$.input.earlierPercents", contains(60.0))), "$.id");
        assertThat(fakeAi.lastInstructions()).isEqualTo(Prompts.FEEDBACK);
        assertThat(fakeAi.lastInput()).contains("\"firstName\":\"Kasun\"").doesNotContain("Dilini", "Perera", "TS-0000");

        putAs(slug, teacher1, "/api/ai-drafts/" + draft + "/approve", Map.of("content", "Use this"))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        // Approving changes no mark: the teacher puts the text in the box and saves the marks.
        getAs(slug, teacher1, "/api/papers/" + unitTest + "/marks") // rows by name: Dilini, Kasun
                .andExpect(jsonPath("$.rows[1].studentId").value(kasun))
                .andExpect(jsonPath("$.rows[1].feedback").isEmpty());

        Long longOne = idFrom(postAs(slug, teacher1, feedbackPath(unitTest, kasun), null), "$.id");
        putAs(slug, teacher1, "/api/ai-drafts/" + longOne + "/approve", Map.of("content", "x".repeat(1001)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void feedbackNeedsASavedMarkAndTheClassTeacher() throws Exception {
        postAs(slug, teacher1, feedbackPath(termTest, dilini), null).andExpect(status().isConflict());
        postAs(slug, login(slug, "t2@x.lk", PASSWORD), feedbackPath(unitTest, kasun), null)
                .andExpect(status().isForbidden());
        createUser(institute, Role.STAFF, "staff@x.lk");
        postAs(slug, login(slug, "staff@x.lk", PASSWORD), feedbackPath(unitTest, kasun), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void aPaperWhoseMarksWereRemovedCanStillBeDeletedWithItsDrafts() throws Exception {
        postAs(slug, teacher1, feedbackPath(termTest, kasun), null).andExpect(status().isCreated());
        Map<String, Object> absent = new HashMap<>();
        absent.put("studentId", kasun);
        absent.put("score", null);
        saveMarks(termTest, List.of(absent));
        deleteAs(slug, teacher1, "/api/papers/" + termTest).andExpect(status().isNoContent());
    }

    @Test
    void aPaperDraftIsEditedApprovedAndPrintedButCreatesNoPaper() throws Exception {
        Long draft = idFrom(postAs(slug, teacher1, "/api/courses/" + physics + "/paper-drafts",
                        Map.of("topic", " Kinematics ", "questions", 5, "maxMarks", 50, "notes", "Two graph questions"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("PAPER"))
                .andExpect(jsonPath("$.title").value("Kinematics"))
                .andExpect(jsonPath("$.studentId").isEmpty())
                .andExpect(jsonPath("$.input.examLevel").value("G.C.E. A/L"))
                .andExpect(jsonPath("$.input.questions").value(5))
                .andExpect(jsonPath("$.input.teacherNotes").value("Two graph questions")), "$.id");
        assertThat(fakeAi.lastType()).isEqualTo(AiDraftType.PAPER);

        putAs(slug, teacher1, "/api/ai-drafts/" + draft, Map.of("content", "1. A question (50 marks)"))
                .andExpect(status().isOk());
        putAs(slug, owner, "/api/ai-drafts/" + draft + "/approve", Map.of("content", "1. A question (50 marks)"))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        getAs(slug, teacher1, "/api/ai-drafts/" + draft)
                .andExpect(jsonPath("$.content").value("1. A question (50 marks)"));
        getAs(slug, teacher1, "/api/courses/" + physics + "/ai-drafts?type=PAPER")
                .andExpect(jsonPath("$[*].id", contains(draft.intValue())));
        getAs(slug, teacher1, "/api/courses/" + physics + "/papers").andExpect(jsonPath("$.length()").value(2));

        postAs(slug, teacher1, "/api/courses/" + physics + "/paper-drafts",
                Map.of("topic", "", "questions", 0, "maxMarks", 50))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.topic").exists())
                .andExpect(jsonPath("$.fieldErrors.questions").exists());
        postAs(slug, login(slug, "t2@x.lk", PASSWORD), "/api/courses/" + physics + "/paper-drafts",
                Map.of("topic", "Waves", "questions", 3, "maxMarks", 30)).andExpect(status().isForbidden());
    }

    // ---- Helpers ----

    private static String feedbackPath(Long paperId, Long studentId) {
        return "/api/papers/" + paperId + "/marks/" + studentId + "/feedback-draft";
    }

    private Long paper(String title) throws Exception {
        return idFrom(postAs(slug, teacher1, "/api/courses/" + physics + "/papers",
                Map.of("title", title, "heldOn", today.toString(), "maxMarks", 50))
                .andExpect(status().isCreated()), "$.id");
    }

    private void saveMarks(Long paperId, List<Map<String, Object>> marks) throws Exception {
        putAs(slug, teacher1, "/api/papers/" + paperId + "/marks", Map.of("marks", marks)).andExpect(status().isOk());
    }

    private static Map<String, Object> mark(Long studentId, int score) {
        return Map.of("studentId", studentId, "score", BigDecimal.valueOf(score));
    }
}
