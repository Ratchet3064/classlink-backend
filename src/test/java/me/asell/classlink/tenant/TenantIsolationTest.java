package me.asell.classlink.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import me.asell.classlink.material.Material;
import me.asell.classlink.material.MaterialRepository;
import me.asell.classlink.notification.Notification;
import me.asell.classlink.notification.NotificationRepository;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.Role;
import me.asell.classlink.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Proves that one institute can never see or use another institute's data.
 * Two institutes, "royal" and "nalanda", each with their own users.
 */
class TenantIsolationTest extends IntegrationTest {

    @Autowired
    UserRepository userRepository;

    String royalSlug;
    String nalandaSlug;
    Institute royal;
    Institute nalanda;

    @BeforeEach
    void createTwoInstitutes() {
        royalSlug = uniqueSlug("royal");
        nalandaSlug = uniqueSlug("nalanda");
        royal = createInstitute(royalSlug);
        nalanda = createInstitute(nalandaSlug);
        TenantContext.runAs(royal.getId(), () ->
                userService.createUser("Royal Teacher", "teacher@royal.test", PASSWORD, Role.TEACHER));
    }

    // ---- Repository level: Hibernate @TenantId filtering ----

    @Test
    void queriesOnlyReturnTheCurrentInstitutesRows() {
        List<AppUser> royalUsers = TenantContext.runAs(royal.getId(), userRepository::findAll);

        assertThat(royalUsers).hasSize(2)
                .allMatch(user -> user.getInstituteId().equals(royal.getId()));
        assertThat(royalUsers).extracting(AppUser::getEmail)
                .containsExactlyInAnyOrder(ownerEmail(royalSlug), "teacher@royal.test");
    }

    @Test
    void findByIdCannotReachAnotherInstitutesRow() {
        Long nalandaOwnerId = TenantContext.runAs(nalanda.getId(),
                () -> userRepository.findByEmail(ownerEmail(nalandaSlug)).orElseThrow().getId());

        assertThat(TenantContext.runAs(royal.getId(), () -> userRepository.findById(nalandaOwnerId))).isEmpty();
        assertThat(TenantContext.runAs(nalanda.getId(), () -> userRepository.findById(nalandaOwnerId))).isPresent();
    }

    @Test
    void withoutAnInstituteNothingIsVisible() {
        assertThat(userRepository.findAll()).isEmpty();
        assertThat(userRepository.findByEmail(ownerEmail(royalSlug))).isEmpty();
    }

    @Test
    void newRowsAreStampedWithTheCurrentInstitute() {
        AppUser created = TenantContext.runAs(nalanda.getId(), () ->
                userService.createUser("Nalanda Staff", "staff@nalanda.test", PASSWORD, Role.STAFF));

        assertThat(created.getInstituteId()).isEqualTo(nalanda.getId());
    }

    @Test
    void sameEmailInTwoInstitutesIsTwoSeparateAccounts() throws Exception {
        TenantContext.runAs(royal.getId(), () ->
                userService.createUser("Shared A", "shared@test.lk", "royal-password", Role.PARENT));
        TenantContext.runAs(nalanda.getId(), () ->
                userService.createUser("Shared B", "shared@test.lk", "nalanda-password", Role.PARENT));

        login(royalSlug, "shared@test.lk", "royal-password");
        login(nalandaSlug, "shared@test.lk", "nalanda-password");
        mockMvc.perform(post("/api/auth/login").with(host(nalandaSlug + ".localhost")).with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"shared@test.lk\",\"password\":\"royal-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    // ---- HTTP level: subdomain + JWT ----

    @Test
    void loginCookieOfOneInstituteIsRejectedOnAnother() throws Exception {
        Cookie royalCookie = login(royalSlug, ownerEmail(royalSlug), PASSWORD);

        mockMvc.perform(get("/api/auth/me").with(host(royalSlug + ".localhost")).cookie(royalCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.institute.slug").value(royalSlug));

        mockMvc.perform(get("/api/auth/me").with(host(nalandaSlug + ".localhost")).cookie(royalCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("This login belongs to a different institute"));
    }

    @Test
    void ownerCannotLogInOnAnotherInstitutesSubdomain() throws Exception {
        mockMvc.perform(post("/api/auth/login").with(host(nalandaSlug + ".localhost")).with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"%s\",\"password\":\"%s\"}".formatted(ownerEmail(royalSlug), PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownSubdomainIs404() throws Exception {
        mockMvc.perform(get("/api/institute").with(host("does-not-exist.localhost")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Institute not found"));
    }

    @Test
    void platformHostHasNoInstituteEndpoints() throws Exception {
        mockMvc.perform(get("/api/auth/me").with(host("localhost"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/institute").with(host("localhost"))).andExpect(status().isNotFound());
    }

    @Test
    void platformEndpointsAreNotAvailableOnAnInstituteHost() throws Exception {
        mockMvc.perform(get("/api/platform/slug-available").param("slug", "abc")
                        .with(host(royalSlug + ".localhost")))
                .andExpect(status().isNotFound());
    }

    @Test
    void foreignHostIs404() throws Exception {
        mockMvc.perform(get("/api/institute").with(host("evil.example.com"))).andExpect(status().isNotFound());
    }

    // ---- Classes, halls and students (feat/classes-students) ----

    @Test
    void anotherInstitutesStudentsClassesAndHallsAreInvisible() throws Exception {
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long nalandaTeacher = createUser(nalanda, Role.TEACHER, "teacher@nalanda.test");
        Long nalandaHall = createHall(nalandaSlug, nalandaOwner, "Main hall");
        Long nalandaCourse = createCourse(nalandaSlug, nalandaOwner, "Physics", nalandaTeacher, nalandaHall);
        Long nalandaStudent = idFrom(registerStudent(nalandaSlug, nalandaOwner, "Nalanda Kid"), "$.id");

        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        getAs(royalSlug, royalOwner, "/api/students/" + nalandaStudent).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/courses/" + nalandaCourse).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/courses/" + nalandaCourse + "/students").andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, "/api/halls/" + nalandaHall, Map.of("name", "Mine", "capacity", 5))
                .andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/students").andExpect(jsonPath("$.totalItems").value(0));
        getAs(royalSlug, royalOwner, "/api/courses").andExpect(jsonPath("$.length()").value(0));
        getAs(royalSlug, royalOwner, "/api/halls").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void cannotUseAnotherInstitutesTeacherHallOrParent() throws Exception {
        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long royalTeacher = createUser(royal, Role.TEACHER, "teacher2@royal.test");
        Long nalandaTeacher = createUser(nalanda, Role.TEACHER, "teacher@nalanda.test");
        Long nalandaHall = createHall(nalandaSlug, nalandaOwner, "Main hall");
        Long nalandaParent = createUser(nalanda, Role.PARENT, "parent@nalanda.test");

        postAs(royalSlug, royalOwner, "/api/courses", courseBody("Maths", nalandaTeacher, null))
                .andExpect(status().isBadRequest());
        postAs(royalSlug, royalOwner, "/api/courses", courseBody("Maths", royalTeacher, nalandaHall))
                .andExpect(status().isBadRequest());
        postAs(royalSlug, royalOwner, "/api/students", Map.of("student", studentDetails("Kid"),
                        "parent", Map.of("existingParentId", nalandaParent)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Parent not found"));
    }

    @Test
    void cannotEnrolInAnotherInstitutesClass() throws Exception {
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long nalandaTeacher = createUser(nalanda, Role.TEACHER, "teacher@nalanda.test");
        Long nalandaCourse = createCourse(nalandaSlug, nalandaOwner, "Physics", nalandaTeacher, null);

        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        Long royalStudent = idFrom(registerStudent(royalSlug, royalOwner, "Royal Kid"), "$.id");
        postAs(royalSlug, royalOwner, "/api/students/" + royalStudent + "/enrollments",
                Map.of("courseId", nalandaCourse))
                .andExpect(status().isNotFound());
    }

    @Test
    void studentCodesAreNumberedSeparatelyPerInstitute() throws Exception {
        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);

        registerStudent(royalSlug, royalOwner, "First Royal").andExpect(jsonPath("$.studentCode").value("TS-00001"));
        registerStudent(royalSlug, royalOwner, "Second Royal").andExpect(jsonPath("$.studentCode").value("TS-00002"));
        registerStudent(nalandaSlug, nalandaOwner, "First Nalanda")
                .andExpect(jsonPath("$.studentCode").value("TS-00001"));
    }

    @Test
    void studentCodeLoginOnlyWorksOnTheStudentsOwnInstitute() throws Exception {
        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        registerStudent(royalSlug, royalOwner, Map.of("student", studentDetails("Royal Kid"),
                "login", Map.of("password", PASSWORD)));
        // Nalanda also has a student TS-00001, but without a login.
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        registerStudent(nalandaSlug, nalandaOwner, "Nalanda Kid");

        login(royalSlug, "TS-00001", PASSWORD);
        postAs(nalandaSlug, null, "/api/auth/login", Map.of("login", "TS-00001", "password", PASSWORD))
                .andExpect(status().isUnauthorized());
    }

    // ---- Fees (feat/fees) ----

    @Test
    void anotherInstitutesInvoicesAndReceiptsCannotBeSeenPaidOrWaived() throws Exception {
        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long nalandaTeacher = createUser(nalanda, Role.TEACHER, "teacher@nalanda.test");
        Long physics = createCourse(nalandaSlug, nalandaOwner, "Physics", nalandaTeacher, null);
        Long maths = createCourse(nalandaSlug, nalandaOwner, "Maths", nalandaTeacher, null);
        Long nalandaStudent = idFrom(registerStudent(nalandaSlug, nalandaOwner, "Nalanda Kid"), "$.id");
        enrollStudent(nalandaSlug, nalandaOwner, nalandaStudent, physics);
        Long paidInvoice = invoiceIds(nalandaSlug, nalandaOwner, nalandaStudent).get(0);
        Long nalandaReceipt = idFrom(payInvoices(nalandaSlug, nalandaOwner, nalandaStudent, List.of(paidInvoice))
                .andExpect(status().isCreated()), "$.id");
        enrollStudent(nalandaSlug, nalandaOwner, nalandaStudent, maths);
        Long unpaidInvoice = invoiceIds(nalandaSlug, nalandaOwner, nalandaStudent).stream()
                .filter(id -> !id.equals(paidInvoice)).findFirst().orElseThrow();
        Long royalStudent = idFrom(registerStudent(royalSlug, royalOwner, "Royal Kid"), "$.id");
        YearMonth month = YearMonth.now(ZoneId.of("Asia/Colombo"));

        getAs(royalSlug, royalOwner, "/api/invoices?month=" + month).andExpect(jsonPath("$.totalItems").value(0));
        getAs(royalSlug, royalOwner, "/api/invoices/summary?month=" + month)
                .andExpect(jsonPath("$.length()").value(0));
        getAs(royalSlug, royalOwner, "/api/students/" + nalandaStudent + "/invoices")
                .andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/payments/" + nalandaReceipt).andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, "/api/invoices/" + unpaidInvoice + "/waive", Map.of("reason", "x"))
                .andExpect(status().isNotFound());
        payInvoices(royalSlug, royalOwner, nalandaStudent, List.of(unpaidInvoice)).andExpect(status().isNotFound());
        payInvoices(royalSlug, royalOwner, royalStudent, List.of(unpaidInvoice)).andExpect(status().isBadRequest());
    }

    @Test
    void receiptsAreNumberedAndInvoicesGeneratedPerInstitute() throws Exception {
        YearMonth nextMonth = YearMonth.now(ZoneId.of("Asia/Colombo")).plusMonths(1);
        for (Institute institute : List.of(royal, nalanda)) {
            String slug = institute.getSlug();
            Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
            Long teacher = createUser(institute, Role.TEACHER, "fees-teacher@x.test");
            Long course = createCourse(slug, owner, "Physics", teacher, null);
            Long student = idFrom(registerStudent(slug, owner, "Kid"), "$.id");
            enrollStudent(slug, owner, student, course);
            payInvoices(slug, owner, student, invoiceIds(slug, owner, student))
                    .andExpect(jsonPath("$.receiptNo").value("R000001"));
        }

        postAs(royalSlug, login(royalSlug, ownerEmail(royalSlug), PASSWORD), "/api/invoices/generate",
                Map.of("month", nextMonth.toString())).andExpect(jsonPath("$.created").value(1));
        getAs(nalandaSlug, login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD), "/api/invoices?month=" + nextMonth)
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    // ---- Sessions and attendance (feat/attendance) ----

    @Test
    void anotherInstitutesSessionsCannotBeSeenOrChanged() throws Exception {
        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long nalandaTeacher = createUser(nalanda, Role.TEACHER, "teacher3@nalanda.test");
        Long nalandaCourse = createDailyCourse(nalandaSlug, nalandaOwner, "Physics", nalandaTeacher);
        Long nalandaStudent = idFrom(registerStudent(nalandaSlug, nalandaOwner, "Nalanda Kid"), "$.id");
        enrollStudent(nalandaSlug, nalandaOwner, nalandaStudent, nalandaCourse);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Colombo"));
        String session = "/api/sessions/" + sessionOn(nalandaSlug, nalandaOwner, nalandaCourse, today);

        getAs(royalSlug, royalOwner, "/api/sessions").andExpect(jsonPath("$.length()").value(0));
        getAs(royalSlug, royalOwner, "/api/sessions?courseId=" + nalandaCourse).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, session).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, session + "/attendance").andExpect(status().isNotFound());
        postAs(royalSlug, royalOwner, session + "/scan", Map.of("code", "TS-00001")).andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, session + "/attendance/" + nalandaStudent, Map.of("status", "PRESENT"))
                .andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, session + "/close", null).andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, session + "/cancel", Map.of("reason", "x")).andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, session + "/move", Map.of("date", today.plusDays(1).toString(),
                "startTime", "08:00", "endTime", "10:00", "reason", "x")).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/students/" + nalandaStudent + "/attendance")
                .andExpect(status().isNotFound());
    }

    @Test
    void aStudentCodeOfAnotherInstituteIsUnknownAtOurDoor() throws Exception {
        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        registerStudent(nalandaSlug, nalandaOwner, "Nalanda Kid"); // TS-00001 there, no such code at royal
        Long teacher = createUser(royal, Role.TEACHER, "teacher3@royal.test");
        Long course = createDailyCourse(royalSlug, royalOwner, "Physics", teacher);
        Long session = sessionOn(royalSlug, royalOwner, course, LocalDate.now(ZoneId.of("Asia/Colombo")));

        scan(royalSlug, royalOwner, session, "TS-00001")
                .andExpect(jsonPath("$.result").value("UNKNOWN_CODE"))
                .andExpect(jsonPath("$.studentName").doesNotExist());
    }

    @Test
    void anotherInstitutesNotificationsCannotBeSeenOrMarked(
            @Autowired NotificationRepository notifications) throws Exception {
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long parent = createUser(nalanda, Role.PARENT, "parent@nalanda.test");
        Long course = createDailyCourse(nalandaSlug, nalandaOwner, "Physics",
                createUser(nalanda, Role.TEACHER, "teacher3@nalanda.test"));
        Long student = idFrom(registerStudent(nalandaSlug, nalandaOwner, Map.of("student", studentDetails("Kid"),
                "parent", Map.of("existingParentId", parent))), "$.id");
        enrollStudent(nalandaSlug, nalandaOwner, student, course);
        Long session = sessionOn(nalandaSlug, nalandaOwner, course, LocalDate.now(ZoneId.of("Asia/Colombo")));
        putAs(nalandaSlug, nalandaOwner, "/api/sessions/" + session + "/close", null).andExpect(status().isOk());
        Long notice = TenantContext.runAs(nalanda.getId(), notifications::findAll).get(0).getId();

        // A royal parent with the same email is another account and sees nothing.
        createUser(royal, Role.PARENT, "parent@nalanda.test");
        Cookie royalParent = login(royalSlug, "parent@nalanda.test", PASSWORD);
        getAs(royalSlug, royalParent, "/api/notifications").andExpect(jsonPath("$.totalItems").value(0));
        getAs(royalSlug, royalParent, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(0));
        putAs(royalSlug, royalParent, "/api/notifications/" + notice + "/read", null)
                .andExpect(status().isNotFound());
        assertThat(TenantContext.runAs(royal.getId(), () -> notifications.findById(notice))).isEmpty();
        List<Notification> nalandaNotices = TenantContext.runAs(nalanda.getId(), notifications::findAll);
        assertThat(nalandaNotices).singleElement().matches(n -> n.getInstituteId().equals(nalanda.getId()) && n.getReadAt() == null);
    }

    // ---- Papers, marks, results and materials (feat/papers-marks) ----

    @Test
    void anotherInstitutesPapersMarksAndResultsCannotBeSeenOrChanged() throws Exception {
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long course = createDailyCourse(nalandaSlug, nalandaOwner, "Physics",
                createUser(nalanda, Role.TEACHER, "teacher4@nalanda.test"));
        Long student = idFrom(registerStudent(nalandaSlug, nalandaOwner, "Nalanda Kid"), "$.id");
        enrollStudent(nalandaSlug, nalandaOwner, student, course);
        String today = LocalDate.now(ZoneId.of("Asia/Colombo")).toString();
        Long paper = idFrom(postAs(nalandaSlug, nalandaOwner, "/api/courses/" + course + "/papers",
                Map.of("title", "Unit test 1", "heldOn", today, "maxMarks", 50))
                .andExpect(status().isCreated()), "$.id");
        Map<String, Object> marks = Map.of("marks", List.of(Map.of("studentId", student, "score", 40)));
        putAs(nalandaSlug, nalandaOwner, "/api/papers/" + paper + "/marks", marks).andExpect(status().isOk());

        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        getAs(royalSlug, royalOwner, "/api/courses/" + course + "/papers").andExpect(status().isNotFound());
        postAs(royalSlug, royalOwner, "/api/courses/" + course + "/papers",
                Map.of("title", "Mine", "heldOn", today, "maxMarks", 50)).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/papers/" + paper).andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, "/api/papers/" + paper,
                Map.of("title", "Mine", "heldOn", today, "maxMarks", 50)).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/papers/" + paper + "/marks").andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, "/api/papers/" + paper + "/marks", marks).andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, "/api/papers/" + paper + "/release", null).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/papers/" + paper).with(host(royalSlug + ".localhost")).with(xsrf())
                .cookie(royalOwner)).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/courses/" + course + "/students/" + student + "/results")
                .andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/students/" + student + "/results").andExpect(status().isNotFound());

        // Nothing changed at nalanda.
        getAs(nalandaSlug, nalandaOwner, "/api/papers/" + paper + "/marks")
                .andExpect(jsonPath("$.paper.title").value("Unit test 1"))
                .andExpect(jsonPath("$.paper.released").value(false))
                .andExpect(jsonPath("$.rows[0].score").value(40));
    }

    @Test
    void anotherInstitutesMaterialsCannotBeListedDownloadedOrDeleted(
            @Autowired MaterialRepository materials, @Value("${app.upload-dir}") String uploadDir) throws Exception {
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long nalandaCourse = createCourse(nalandaSlug, nalandaOwner, "Physics",
                createUser(nalanda, Role.TEACHER, "teacher4@nalanda.test"), null);
        Long nalandaMaterial = idFrom(upload(nalandaSlug, nalandaOwner, nalandaCourse), "$.id");
        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        Long royalCourse = createCourse(royalSlug, royalOwner, "Maths",
                createUser(royal, Role.TEACHER, "teacher4@royal.test"), null);
        Long royalMaterial = idFrom(upload(royalSlug, royalOwner, royalCourse), "$.id");

        getAs(royalSlug, royalOwner, "/api/courses/" + nalandaCourse + "/materials").andExpect(status().isNotFound());
        upload(royalSlug, royalOwner, nalandaCourse).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/materials/" + nalandaMaterial + "/file").andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/materials/" + nalandaMaterial).with(host(royalSlug + ".localhost"))
                .with(xsrf()).cookie(royalOwner)).andExpect(status().isNotFound());

        // Each file sits in its own institute's folder, and only there.
        Material nalandaRow = TenantContext.runAs(nalanda.getId(), () -> materials.findById(nalandaMaterial))
                .orElseThrow();
        Material royalRow = TenantContext.runAs(royal.getId(), () -> materials.findById(royalMaterial))
                .orElseThrow();
        Path root = Path.of(uploadDir);
        assertThat(root.resolve(nalanda.getId().toString()).resolve(nalandaRow.getStorageKey())).exists();
        assertThat(root.resolve(royal.getId().toString()).resolve(royalRow.getStorageKey())).exists();
        assertThat(root.resolve(royal.getId().toString()).resolve(nalandaRow.getStorageKey())).doesNotExist();
        assertThat(Files.exists(root.resolve(nalanda.getId().toString()).resolve(royalRow.getStorageKey())))
                .isFalse();
    }

    private ResultActions upload(String slug, Cookie user, Long courseId) throws Exception {
        byte[] pdf = "%PDF-1.7\nnotes".getBytes(StandardCharsets.US_ASCII);
        return mockMvc.perform(multipart("/api/courses/" + courseId + "/materials")
                .file(new MockMultipartFile("file", "notes.pdf", "application/pdf", pdf))
                .param("title", "Notes")
                .with(host(slug + ".localhost")).with(xsrf()).cookie(user));
    }

    // ---- AI (feat/ai) ----

    @Test
    void anotherInstitutesAtRiskStudentsAndAiDraftsAreOutOfReach() throws Exception {
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long teacher = createUser(nalanda, Role.TEACHER, "teacher6@nalanda.test");
        Long physics = createDailyCourse(nalandaSlug, nalandaOwner, "Physics", teacher);
        Long maths = createDailyCourse(nalandaSlug, nalandaOwner, "Maths", teacher);
        Long kid = idFrom(registerStudent(nalandaSlug, nalandaOwner, "Absent Kid"), "$.id");
        enrollStudent(nalandaSlug, nalandaOwner, kid, physics);
        enrollStudent(nalandaSlug, nalandaOwner, kid, maths);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Colombo"));
        for (Long course : List.of(physics, maths)) {
            putAs(nalandaSlug, nalandaOwner, "/api/sessions/" + sessionOn(nalandaSlug, nalandaOwner, course, today)
                    + "/close", null).andExpect(status().isOk());
        }
        getAs(nalandaSlug, nalandaOwner, "/api/risk").andExpect(jsonPath("$.length()").value(1));
        Long draft = idFrom(postAs(nalandaSlug, nalandaOwner, "/api/courses/" + physics + "/paper-drafts",
                Map.of("topic", "Waves", "questions", 3, "maxMarks", 30)).andExpect(status().isCreated()), "$.id");

        Cookie royalOwner = login(royalSlug, ownerEmail(royalSlug), PASSWORD);
        getAs(royalSlug, royalOwner, "/api/risk").andExpect(jsonPath("$.length()").value(0));
        postAs(royalSlug, royalOwner, "/api/risk/" + kid + "/explanation", null).andExpect(status().isConflict());
        getAs(royalSlug, royalOwner, "/api/ai-drafts/" + draft).andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, "/api/ai-drafts/" + draft, Map.of("content", "x")).andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, "/api/ai-drafts/" + draft + "/approve", Map.of("content", "x"))
                .andExpect(status().isNotFound());
        putAs(royalSlug, royalOwner, "/api/ai-drafts/" + draft + "/reject", null).andExpect(status().isNotFound());
        getAs(royalSlug, royalOwner, "/api/courses/" + physics + "/ai-drafts?type=PAPER")
                .andExpect(status().isNotFound());
        postAs(royalSlug, royalOwner, "/api/courses/" + physics + "/students/" + kid + "/summaries",
                Map.of("month", YearMonth.from(today).toString())).andExpect(status().isNotFound());
        getAs(nalandaSlug, nalandaOwner, "/api/ai-drafts/" + draft).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    // ---- Reports (feat/reports) ----

    @Test
    void anotherInstitutesMoneyAttendanceAndResultsStayOutOfTheDashboard() throws Exception {
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long course = createDailyCourse(nalandaSlug, nalandaOwner, "Physics",
                createUser(nalanda, Role.TEACHER, "teacher5@nalanda.test"));
        Long paid = idFrom(registerStudent(nalandaSlug, nalandaOwner, "Paid Kid"), "$.id");
        Long unpaid = idFrom(registerStudent(nalandaSlug, nalandaOwner, "Unpaid Kid"), "$.id");
        enrollStudent(nalandaSlug, nalandaOwner, paid, course);
        enrollStudent(nalandaSlug, nalandaOwner, unpaid, course);
        payInvoices(nalandaSlug, nalandaOwner, paid, invoiceIds(nalandaSlug, nalandaOwner, paid))
                .andExpect(status().isCreated());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Colombo"));
        Long session = sessionOn(nalandaSlug, nalandaOwner, course, today);
        scan(nalandaSlug, nalandaOwner, session, "TS-00001");
        putAs(nalandaSlug, nalandaOwner, "/api/sessions/" + session + "/close", null).andExpect(status().isOk());
        Long paper = idFrom(postAs(nalandaSlug, nalandaOwner, "/api/courses/" + course + "/papers",
                Map.of("title", "Unit test 1", "heldOn", today.toString(), "maxMarks", 50)), "$.id");
        putAs(nalandaSlug, nalandaOwner, "/api/papers/" + paper + "/marks",
                Map.of("marks", List.of(Map.of("studentId", paid, "score", 40)))).andExpect(status().isOk());

        getAs(nalandaSlug, nalandaOwner, "/api/reports/dashboard")
                .andExpect(jsonPath("$.headline.activeStudents").value(2))
                .andExpect(jsonPath("$.income.courses.length()").value(1))
                .andExpect(jsonPath("$.unpaid.length()").value(1))
                .andExpect(jsonPath("$.attendance.courses.length()").value(1))
                .andExpect(jsonPath("$.results.length()").value(1));
        getAs(royalSlug, login(royalSlug, ownerEmail(royalSlug), PASSWORD), "/api/reports/dashboard")
                .andExpect(jsonPath("$.headline.activeStudents").value(0))
                .andExpect(jsonPath("$.headline.receivedThisMonth").value(0))
                .andExpect(jsonPath("$.headline.unpaid").value(0))
                .andExpect(jsonPath("$.headline.attendancePercent").doesNotExist())
                .andExpect(jsonPath("$.income.courses.length()").value(0))
                .andExpect(jsonPath("$.unpaid.length()").value(0))
                .andExpect(jsonPath("$.attendance.courses.length()").value(0))
                .andExpect(jsonPath("$.results.length()").value(0));
    }

    @Test
    void anotherInstitutesAuditLogIsInvisible() throws Exception {
        Cookie nalandaOwner = login(nalandaSlug, ownerEmail(nalandaSlug), PASSWORD);
        Long nalandaStaff = createUser(nalanda, Role.STAFF, "staff2@nalanda.test");
        putAs(nalandaSlug, nalandaOwner, "/api/users/" + nalandaStaff + "/active", Map.of("active", false));

        getAs(nalandaSlug, nalandaOwner, "/api/audit-log").andExpect(jsonPath("$.totalItems").value(1));
        getAs(royalSlug, login(royalSlug, ownerEmail(royalSlug), PASSWORD), "/api/audit-log")
                .andExpect(jsonPath("$.totalItems").value(0));
    }
}
