package me.asell.classlink.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.UUID;
import me.asell.classlink.auth.AuthCookies;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.tenant.dto.SignUpRequest;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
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

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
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
                "Institute " + slug, slug, "Owner of " + slug, ownerEmail(slug), PASSWORD));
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
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie(AuthCookies.NAME);
    }
}
