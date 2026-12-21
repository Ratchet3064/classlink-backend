package me.asell.classlink.student;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import me.asell.classlink.student.dto.RegisterStudentRequest;
import me.asell.classlink.student.dto.StudentDetailsInput;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Registering students with parents and logins, enrolment, and personal timetables. */
class StudentTest extends IntegrationTest {

    @Autowired
    StudentService studentService;

    String slug;
    Institute institute;
    Cookie staff;
    Long teacherId;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("student");
        institute = createInstitute(slug);
        createUser(institute, Role.STAFF, "staff@x.lk");
        staff = login(slug, "staff@x.lk", PASSWORD);
        teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
    }

    @Test
    void registerSiblingsWithOneParentAndLogInAsEachOfThem() throws Exception {
        var first = registerStudent(slug, staff, Map.of(
                "student", studentDetails("Kasun Silva"),
                "parent", Map.of("newParent", Map.of("fullName", "Nimali Silva", "email", "nimali@x.lk",
                        "phone", "0771112222", "password", PASSWORD)),
                "login", Map.of("password", PASSWORD)))
                .andExpect(jsonPath("$.studentCode").value("TS-00001"))
                .andExpect(jsonPath("$.parent.fullName").value("Nimali Silva"))
                .andExpect(jsonPath("$.parent.role").value("PARENT"))
                .andExpect(jsonPath("$.login.role").value("STUDENT"))
                .andExpect(jsonPath("$.login.email").doesNotExist());
        Long parentId = idFrom(first, "$.parent.id");

        getAs(slug, staff, "/api/users/parents?q=nimali")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(parentId));
        registerStudent(slug, staff, Map.of(
                "student", studentDetails("Dilini Silva"),
                "parent", Map.of("existingParentId", parentId)))
                .andExpect(jsonPath("$.studentCode").value("TS-00002"))
                .andExpect(jsonPath("$.parent.id").value(parentId))
                .andExpect(jsonPath("$.login").doesNotExist());

        // The student logs in with the code (any case), the parent with email.
        Cookie student = login(slug, "ts-00001", PASSWORD);
        getAs(slug, student, "/api/auth/me").andExpect(jsonPath("$.role").value("STUDENT"));
        login(slug, "nimali@x.lk", PASSWORD);
    }

    @Test
    void aFailedRegistrationSavesNothingAndUsesNoCode() throws Exception {
        createUser(institute, Role.PARENT, "taken@x.lk");
        postAs(slug, staff, "/api/students", Map.of(
                "student", studentDetails("Kasun Silva"),
                "parent", Map.of("newParent", Map.of("fullName", "P", "email", "taken@x.lk", "password", PASSWORD))))
                .andExpect(status().isConflict());

        getAs(slug, staff, "/api/students").andExpect(jsonPath("$.totalItems").value(0));
        registerStudent(slug, staff, "Next Student").andExpect(jsonPath("$.studentCode").value("TS-00001"));
    }

    @Test
    void enrolLeaveAndRejoinAClass() throws Exception {
        Long courseId = createCourse(slug, staff, "Physics", teacherId, null);
        Long studentId = idFrom(registerStudent(slug, staff, "Kasun Silva"), "$.id");
        String enrol = "/api/students/" + studentId + "/enrollments";

        Long enrollmentId = idFrom(postAs(slug, staff, enrol, Map.of("courseId", courseId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE")), "$.id");
        postAs(slug, staff, enrol, Map.of("courseId", courseId)).andExpect(status().isConflict());
        getAs(slug, staff, "/api/courses/" + courseId + "/students").andExpect(jsonPath("$.length()").value(1));

        putAs(slug, staff, "/api/enrollments/" + enrollmentId + "/leave", null)
                .andExpect(jsonPath("$.status").value("LEFT"))
                .andExpect(jsonPath("$.leftOn").exists());
        getAs(slug, staff, "/api/courses/" + courseId + "/students").andExpect(jsonPath("$.length()").value(0));

        postAs(slug, staff, enrol, Map.of("courseId", courseId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(enrollmentId))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.leftOn").doesNotExist());
    }

    @Test
    void searchByNameCodeOrPhoneWithPaging() throws Exception {
        for (int i = 1; i <= 21; i++) {
            registerStudent(slug, staff, "Student " + i);
        }
        registerStudent(slug, staff, Map.of("student", Map.of("fullName", "Amaya Fernando", "grade", 11,
                "phone", "0779998888")));

        getAs(slug, staff, "/api/students")
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.totalItems").value(22))
                .andExpect(jsonPath("$.totalPages").value(2));
        getAs(slug, staff, "/api/students?page=1").andExpect(jsonPath("$.items.length()").value(2));
        getAs(slug, staff, "/api/students?q=amaya").andExpect(jsonPath("$.totalItems").value(1));
        getAs(slug, staff, "/api/students?q=99988").andExpect(jsonPath("$.totalItems").value(1));
        getAs(slug, staff, "/api/students?q=ts-00022").andExpect(jsonPath("$.items[0].fullName").value("Amaya Fernando"));
    }

    @Test
    void eachTimetableShowsOnlyTheUsersOwnClasses() throws Exception {
        Long physics = createCourse(slug, staff, "Physics", teacherId, null);
        Long otherTeacher = createUser(institute, Role.TEACHER, "other@x.lk");
        Long chemistry = createCourse(slug, staff, "Chemistry", otherTeacher, null);

        Long parentA = createUser(institute, Role.PARENT, "parent-a@x.lk");
        Long kid1 = idFrom(registerStudent(slug, staff, Map.of("student", studentDetails("Kid One"),
                "parent", Map.of("existingParentId", parentA), "login", Map.of("password", PASSWORD))), "$.id");
        Long kid2 = idFrom(registerStudent(slug, staff, Map.of("student", studentDetails("Kid Two"),
                "parent", Map.of("existingParentId", parentA))), "$.id");
        Long stranger = idFrom(registerStudent(slug, staff, "Stranger"), "$.id");
        postAs(slug, staff, "/api/students/" + kid1 + "/enrollments", Map.of("courseId", physics));
        postAs(slug, staff, "/api/students/" + kid2 + "/enrollments", Map.of("courseId", chemistry));
        postAs(slug, staff, "/api/students/" + stranger + "/enrollments", Map.of("courseId", chemistry));

        getAs(slug, login(slug, "TS-00001", PASSWORD), "/api/timetable")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].courseName").value("Physics"));
        getAs(slug, login(slug, "parent-a@x.lk", PASSWORD), "/api/timetable")
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.studentName == 'Kid One')].courseName").value("Physics"))
                .andExpect(jsonPath("$[?(@.studentName == 'Kid Two')].courseName").value("Chemistry"));
        getAs(slug, login(slug, "teacher@x.lk", PASSWORD), "/api/timetable")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].courseName").value("Physics"));
        getAs(slug, staff, "/api/timetable").andExpect(status().isForbidden());
    }

    @Test
    void studentsAndParentsCannotUseStaffEndpoints() throws Exception {
        registerStudent(slug, staff, Map.of("student", studentDetails("Kid"), "login", Map.of("password", PASSWORD)));
        Cookie student = login(slug, "TS-00001", PASSWORD);
        Cookie teacher = login(slug, "teacher@x.lk", PASSWORD);

        getAs(slug, student, "/api/students").andExpect(status().isForbidden());
        getAs(slug, student, "/api/courses").andExpect(status().isForbidden());
        getAs(slug, teacher, "/api/students").andExpect(status().isForbidden());
        postAs(slug, teacher, "/api/students", Map.of("student", studentDetails("X"))).andExpect(status().isForbidden());
    }

    @Test
    void simultaneousRegistrationsGetDifferentCodes() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<String>> tasks = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                String name = "Racer " + i;
                tasks.add(() -> TenantContext.runAs(institute.getId(), () -> studentService.register(
                        new RegisterStudentRequest(new StudentDetailsInput(name, 10, null, null, null), null, null))
                        .studentCode()));
            }
            List<String> codes = new ArrayList<>();
            for (Future<String> f : pool.invokeAll(tasks)) {
                codes.add(f.get());
            }
            assertThat(codes).doesNotHaveDuplicates().hasSize(8);
        } finally {
            pool.shutdown();
        }
    }
}
