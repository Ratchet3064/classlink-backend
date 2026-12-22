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
import java.time.YearMonth;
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
 * A2 progress summaries. Teacher 1's Physics class: Kasun (TS-00001, with a login and a parent) and
 * Dilini (TS-00002). Kasun attends today's session; Dilini doesn't. Kasun has 40/50 on the released
 * "Unit test" and 10/50 on the unreleased "Draft quiz". Nimal is in teacher 2's Chemistry class.
 */
class SummaryTest extends IntegrationTest {

    @Autowired
    Clock clock;

    String slug;
    Institute institute;
    Cookie owner;
    Cookie teacher1;
    YearMonth month;
    Long physics;
    Long kasun;
    Long nimal;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("summary");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        LocalDate today = LocalDate.now(clock);
        month = YearMonth.from(today);
        Long t1 = createUser(institute, Role.TEACHER, "t1@x.lk");
        Long t2 = createUser(institute, Role.TEACHER, "t2@x.lk");
        teacher1 = login(slug, "t1@x.lk", PASSWORD);
        physics = createDailyCourse(slug, owner, "Physics", t1);
        Long chemistry = createDailyCourse(slug, owner, "Chemistry", t2);

        Map<String, Object> body = new HashMap<>();
        body.put("student", studentDetails("Kasun Perera"));
        body.put("login", Map.of("password", PASSWORD));
        body.put("parent", Map.of("newParent", Map.of("fullName", "Nimali Perera", "email", "nimali@x.lk",
                "password", PASSWORD)));
        kasun = idFrom(registerStudent(slug, owner, body), "$.id");
        enrollStudent(slug, owner, kasun, physics);
        Long dilini = idFrom(registerStudent(slug, owner, "Dilini Fernando"), "$.id");
        enrollStudent(slug, owner, dilini, physics);
        nimal = idFrom(registerStudent(slug, owner, "Nimal Silva"), "$.id");
        enrollStudent(slug, owner, nimal, chemistry);

        Long session = sessionOn(slug, owner, physics, today);
        scan(slug, owner, session, "TS-00001").andExpect(status().isOk());
        putAs(slug, owner, "/api/sessions/" + session + "/close", null).andExpect(status().isOk());

        Long released = paper("Unit test", today);
        saveMarks(released, List.of(mark(kasun, 40, "Good work on vectors"), mark(dilini, 30, null)));
        putAs(slug, teacher1, "/api/papers/" + released + "/release", null).andExpect(status().isOk());
        saveMarks(paper("Draft quiz", today), List.of(mark(kasun, 10, null)));
    }

    @Test
    void theParentSeesTheTeachersTextOnlyAfterApproval() throws Exception {
        Long draft = idFrom(draftSummary(teacher1, kasun, month)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.studentName").value("Kasun Perera"))
                .andExpect(jsonPath("$.content").value("AI text: PROGRESS_SUMMARY"))
                .andExpect(jsonPath("$.input.firstName").value("Kasun"))
                .andExpect(jsonPath("$.input.sessionsAttended").value(1))
                .andExpect(jsonPath("$.input.sessionsHeld").value(1))
                .andExpect(jsonPath("$.input.papers[*].title", contains("Unit test")))
                .andExpect(jsonPath("$.input.papers[0].percent").value(80.0))
                .andExpect(jsonPath("$.input.papers[0].classAveragePercent").value(70.0))
                .andExpect(jsonPath("$.input.papers[0].teacherFeedback").value("Good work on vectors")), "$.id");
        assertThat(fakeAi.lastInstructions()).isEqualTo(Prompts.PROGRESS_SUMMARY);
        assertThat(fakeAi.lastInput()).doesNotContain("Dilini", "Draft quiz", "Perera", "TS-0000", "Royal College");

        Cookie student = login(slug, "TS-00001", PASSWORD);
        Cookie parent = login(slug, "nimali@x.lk", PASSWORD);
        getAs(slug, parent, "/api/results/mine").andExpect(jsonPath("$[0].summaries.length()").value(0));
        draftSummary(teacher1, kasun, month).andExpect(status().isConflict()); // one per month

        putAs(slug, teacher1, "/api/ai-drafts/" + draft, Map.of("content", "First edit"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
        getAs(slug, student, "/api/results/mine").andExpect(jsonPath("$[0].summaries.length()").value(0));
        putAs(slug, teacher1, "/api/ai-drafts/" + draft + "/approve", Map.of("content", "  Edited by the teacher "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        for (Cookie reader : List.of(student, parent)) {
            getAs(slug, reader, "/api/results/mine")
                    .andExpect(jsonPath("$[0].summaries[0].month").value(month.toString()))
                    .andExpect(jsonPath("$[0].summaries[0].content").value("Edited by the teacher"));
            getAs(slug, reader, "/api/notifications")
                    .andExpect(jsonPath("$.items[0].type").value("PROGRESS_SUMMARY"));
        }

        // Approved is final.
        putAs(slug, teacher1, "/api/ai-drafts/" + draft, Map.of("content", "Later")).andExpect(status().isConflict());
        putAs(slug, teacher1, "/api/ai-drafts/" + draft + "/reject", null).andExpect(status().isConflict());
    }

    @Test
    void aRejectedSummaryStaysHiddenAndCanBeDraftedAgain() throws Exception {
        Long draft = idFrom(draftSummary(owner, kasun, month).andExpect(status().isCreated()), "$.id");
        putAs(slug, owner, "/api/ai-drafts/" + draft + "/reject", null)
                .andExpect(jsonPath("$.status").value("REJECTED"));
        getAs(slug, login(slug, "TS-00001", PASSWORD), "/api/results/mine")
                .andExpect(jsonPath("$[0].summaries.length()").value(0));
        getAs(slug, login(slug, "nimali@x.lk", PASSWORD), "/api/notifications")
                .andExpect(jsonPath("$.items[*].type", not(hasItem("PROGRESS_SUMMARY"))));
        draftSummary(owner, kasun, month).andExpect(status().isCreated());
        getAs(slug, owner, "/api/courses/" + physics + "/ai-drafts?type=PROGRESS_SUMMARY&month=" + month)
                .andExpect(jsonPath("$[*].status", contains("DRAFT", "REJECTED")));
    }

    @Test
    void onlyTheOwnerAndTheClassTeacherWriteSummaries() throws Exception {
        createUser(institute, Role.STAFF, "staff@x.lk");
        Cookie staff = login(slug, "staff@x.lk", PASSWORD);
        Cookie teacher2 = login(slug, "t2@x.lk", PASSWORD);
        draftSummary(staff, kasun, month).andExpect(status().isForbidden());
        draftSummary(teacher2, kasun, month).andExpect(status().isForbidden());

        Long draft = idFrom(draftSummary(teacher1, kasun, month), "$.id");
        putAs(slug, teacher2, "/api/ai-drafts/" + draft + "/approve", Map.of("content", "x"))
                .andExpect(status().isForbidden());
        getAs(slug, teacher2, "/api/ai-drafts/" + draft).andExpect(status().isForbidden());
        getAs(slug, staff, "/api/courses/" + physics + "/ai-drafts?type=PROGRESS_SUMMARY")
                .andExpect(status().isForbidden());
        putAs(slug, teacher1, "/api/ai-drafts/" + draft + "/approve", Map.of("content", " "))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theMonthMustHaveSomethingToSummarise() throws Exception {
        draftSummary(teacher1, kasun, month.plusMonths(1)).andExpect(status().isBadRequest());
        draftSummary(teacher1, kasun, month.minusMonths(1)).andExpect(status().isConflict());
        draftSummary(owner, nimal, month).andExpect(status().isNotFound()); // not in Physics

        fakeAi.setAvailable(false);
        draftSummary(teacher1, kasun, month).andExpect(status().isServiceUnavailable());
        getAs(slug, teacher1, "/api/courses/" + physics + "/ai-drafts?type=PROGRESS_SUMMARY")
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ---- Helpers ----

    private ResultActions draftSummary(Cookie user, Long studentId, YearMonth m) throws Exception {
        return postAs(slug, user, "/api/courses/" + physics + "/students/" + studentId + "/summaries",
                Map.of("month", m.toString()));
    }

    private Long paper(String title, LocalDate heldOn) throws Exception {
        return idFrom(postAs(slug, teacher1, "/api/courses/" + physics + "/papers",
                Map.of("title", title, "heldOn", heldOn.toString(), "maxMarks", 50))
                .andExpect(status().isCreated()), "$.id");
    }

    private void saveMarks(Long paperId, List<Map<String, Object>> marks) throws Exception {
        putAs(slug, teacher1, "/api/papers/" + paperId + "/marks", Map.of("marks", marks)).andExpect(status().isOk());
    }

    private static Map<String, Object> mark(Long studentId, int score, String feedback) {
        Map<String, Object> mark = new HashMap<>();
        mark.put("studentId", studentId);
        mark.put("score", BigDecimal.valueOf(score));
        mark.put("feedback", feedback);
        return mark;
    }
}
