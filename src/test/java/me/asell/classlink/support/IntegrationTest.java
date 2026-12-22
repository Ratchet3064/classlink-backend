package me.asell.classlink.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.asell.classlink.auth.AuthCookies;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.tenant.dto.SignUpRequest;
import me.asell.classlink.user.Role;
import me.asell.classlink.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Base class for tests that need the whole app and a real MySQL 8.
 *
 * One MySQL container is started once and shared by all test classes (fast, and Spring can
 * reuse the same application context). Tests create their own institutes with unique slugs,
 * so they don't interfere with each other. Skipped when Docker is not available.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FakeAiWriter.Config.class) // the AI is always the fake in tests
@Testcontainers(disabledWithoutDocker = true)
public abstract class IntegrationTest {

    public static final String PASSWORD = "password123";

    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    static {
        if (DockerClientFactory.instance().isDockerAvailable()) {
            MYSQL.start();
        }
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected InstituteService instituteService;

    @Autowired
    protected UserService userService;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected FakeAiWriter fakeAi;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
        fakeAi.setAvailable(true);
    }

    /** Sends the request to the given host, e.g. "royal.localhost" (like the browser would). */
    protected static RequestPostProcessor host(String host) {
        return request -> {
            request.setServerName(host);
            return request;
        };
    }

    /**
     * Adds a CSRF token the way our frontend does: the XSRF-TOKEN cookie plus the same value in
     * the X-XSRF-TOKEN header. (We don't use Spring's csrf() test helper, because it replaces the
     * real cookie-based token repository for the rest of the test run.)
     */
    protected static RequestPostProcessor xsrf() {
        return request -> {
            String token = "test-xsrf-token";
            Cookie[] existing = request.getCookies() != null ? request.getCookies() : new Cookie[0];
            Cookie[] cookies = Arrays.copyOf(existing, existing.length + 1);
            cookies[existing.length] = new Cookie("XSRF-TOKEN", token);
            request.setCookies(cookies);
            request.addHeader("X-XSRF-TOKEN", token);
            return request;
        };
    }

    /** "royal" -> "royal-1a2b3c": unique per test run, still a valid slug. */
    protected static String uniqueSlug(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 6);
    }

    /** Creates an institute with an OWNER account (email owner@<slug>.test, password PASSWORD). */
    protected Institute createInstitute(String slug) {
        return instituteService.signUp(new SignUpRequest(
                "Institute " + slug, slug, "TS", "Owner of " + slug, ownerEmail(slug), PASSWORD));
    }

    protected static String ownerEmail(String slug) {
        return "owner@" + slug + ".test";
    }

    /** Logs in on the institute's subdomain and returns the CL_SESSION cookie. */
    protected Cookie login(String slug, String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                        .with(host(slug + ".localhost"))
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie(AuthCookies.NAME);
    }

    /** Creates a user directly (no HTTP) in the given institute. Returns the user's id. */
    protected Long createUser(Institute institute, Role role, String email) {
        return TenantContext.runAs(institute.getId(),
                () -> userService.createUser("User " + email, email, PASSWORD, role)).getId();
    }

    /** GET on the institute's subdomain with a login cookie (or null for none). */
    protected ResultActions getAs(String slug, Cookie session, String path) throws Exception {
        MockHttpServletRequestBuilder request = get(path).with(host(slug + ".localhost"));
        if (session != null) {
            request.cookie(session);
        }
        return mockMvc.perform(request);
    }

    /** POST a JSON body (any object or a JSON string) with a login cookie and the CSRF header. */
    protected ResultActions postAs(String slug, Cookie session, String path, Object body) throws Exception {
        return mockMvc.perform(withJson(post(path), slug, session, body));
    }

    protected ResultActions putAs(String slug, Cookie session, String path, Object body) throws Exception {
        return mockMvc.perform(withJson(put(path), slug, session, body));
    }

    protected ResultActions deleteAs(String slug, Cookie session, String path) throws Exception {
        return mockMvc.perform(withJson(delete(path), slug, session, null));
    }

    /** Reads a number from a JSON response, e.g. idFrom(result, "$.id"). */
    protected static Long idFrom(ResultActions result, String jsonPath) throws Exception {
        Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), jsonPath);
        return id.longValue();
    }

    private MockHttpServletRequestBuilder withJson(MockHttpServletRequestBuilder request, String slug,
                                                   Cookie session, Object body) throws Exception {
        request.with(host(slug + ".localhost")).with(xsrf());
        if (session != null) {
            request.cookie(session);
        }
        if (body != null) {
            String json = body instanceof String text ? text : objectMapper.writeValueAsString(body);
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request;
    }

    // ---- Test data through the real API (as the logged-in owner or staff member) ----

    protected Long createHall(String slug, Cookie session, String name) throws Exception {
        return idFrom(postAs(slug, session, "/api/halls", Map.of("name", name, "capacity", 100))
                .andExpect(status().isCreated()), "$.id");
    }

    /** A class with one slot, Saturday 08:00-10:00, fee 2500. {@code hallId} may be null. */
    protected Long createCourse(String slug, Cookie session, String name, Long teacherId, Long hallId)
            throws Exception {
        return idFrom(postAs(slug, session, "/api/courses", courseBody(name, teacherId, hallId))
                .andExpect(status().isCreated()), "$.id");
    }

    /** A class held every day from 00:00 to 23:59, so it always has a session today. */
    protected Long createDailyCourse(String slug, Cookie session, String name, Long teacherId) throws Exception {
        Map<String, Object> body = courseBody(name, teacherId, null);
        body.put("schedule", Arrays.stream(DayOfWeek.values())
                .map(day -> Map.of("dayOfWeek", day, "startTime", "00:00", "endTime", "23:59")).toList());
        return idFrom(postAs(slug, session, "/api/courses", body).andExpect(status().isCreated()), "$.id");
    }

    /** The id of the class's session on the given date. */
    protected Long sessionOn(String slug, Cookie session, Long courseId, LocalDate date) throws Exception {
        String json = getAs(slug, session, "/api/sessions?courseId=" + courseId)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(json, "$[?(@.date == '" + date + "')].id");
        return ids.get(0).longValue();
    }

    protected ResultActions scan(String slug, Cookie session, Long sessionId, String code) throws Exception {
        return postAs(slug, session, "/api/sessions/" + sessionId + "/scan", Map.of("code", code));
    }

    protected static Map<String, Object> courseBody(String name, Long teacherId, Long hallId) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("subject", "Combined Maths");
        body.put("grade", 12);
        body.put("teacherId", teacherId);
        body.put("hallId", hallId);
        body.put("monthlyFee", 2500);
        body.put("schedule", List.of(Map.of("dayOfWeek", "SATURDAY", "startTime", "08:00", "endTime", "10:00")));
        return body;
    }

    /** Registers a student with no parent and no login. Returns the response, e.g. for $.id and $.studentCode. */
    protected ResultActions registerStudent(String slug, Cookie session, String fullName) throws Exception {
        return registerStudent(slug, session, Map.of("student", studentDetails(fullName)));
    }

    protected ResultActions registerStudent(String slug, Cookie session, Map<String, Object> body) throws Exception {
        return postAs(slug, session, "/api/students", body).andExpect(status().isCreated());
    }

    protected static Map<String, Object> studentDetails(String fullName) {
        return Map.of("fullName", fullName, "grade", 12, "examYear", 2027, "school", "Royal College");
    }

    /** Enrols the student (which also creates this month's invoice). Returns the enrolment's id. */
    protected Long enrollStudent(String slug, Cookie session, Long studentId, Long courseId) throws Exception {
        return idFrom(postAs(slug, session, "/api/students/" + studentId + "/enrollments",
                Map.of("courseId", courseId)).andExpect(status().isCreated()), "$.id");
    }

    /** Ids of all the student's invoices, newest month first. */
    protected List<Long> invoiceIds(String slug, Cookie session, Long studentId) throws Exception {
        String json = getAs(slug, session, "/api/students/" + studentId + "/invoices")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(json, "$[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    protected ResultActions payInvoices(String slug, Cookie session, Long studentId, List<Long> invoiceIds)
            throws Exception {
        return postAs(slug, session, "/api/payments",
                Map.of("studentId", studentId, "invoiceIds", invoiceIds, "method", "CASH"));
    }
}
