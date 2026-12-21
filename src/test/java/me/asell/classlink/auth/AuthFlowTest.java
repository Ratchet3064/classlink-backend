package me.asell.classlink.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import me.asell.classlink.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Sign-up, login, me, change password and logout, the way the browser does them. */
class AuthFlowTest extends IntegrationTest {

    private ResultActions signUp(String slug) throws Exception {
        String json = """
                {"instituteName":"Royal Tuition","slug":"%s","studentCodePrefix":"RT","ownerName":"Nimal Perera",
                 "ownerEmail":"Nimal@Royal.lk","ownerPassword":"%s"}""".formatted(slug, PASSWORD);
        return mockMvc.perform(post("/api/platform/institutes").with(host("localhost")).with(xsrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions loginRequest(String slug, String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").with(host(slug + ".localhost")).with(xsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    @Test
    void signUpLoginChangePasswordAndLogout() throws Exception {
        String slug = uniqueSlug("flow");
        String host = slug + ".localhost";

        signUp(slug).andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value(slug));

        // Email is case-insensitive (stored lowercase)
        Cookie session = loginRequest(slug, "nimal@royal.lk", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(cookie().httpOnly(AuthCookies.NAME, true))
                .andReturn().getResponse().getCookie(AuthCookies.NAME);
        assertThat(session).isNotNull();

        mockMvc.perform(get("/api/auth/me").with(host(host)).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nimal Perera"))
                .andExpect(jsonPath("$.email").value("nimal@royal.lk"))
                .andExpect(jsonPath("$.institute.name").value("Royal Tuition"));

        mockMvc.perform(put("/api/auth/password").with(host(host)).with(xsrf()).cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"new-password-1\"}".formatted(PASSWORD)))
                .andExpect(status().isNoContent());
        loginRequest(slug, "nimal@royal.lk", PASSWORD).andExpect(status().isUnauthorized());
        loginRequest(slug, "nimal@royal.lk", "new-password-1").andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/logout").with(host(host)).with(xsrf()).cookie(session))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge(AuthCookies.NAME, 0));
        mockMvc.perform(get("/api/auth/me").with(host(host)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
        String slug = uniqueSlug("wrong");
        createInstitute(slug);

        loginRequest(slug, ownerEmail(slug), "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Wrong email, student code or password"));
        loginRequest(slug, "nobody@nowhere.lk", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Wrong email, student code or password"));
    }

    @Test
    void wrongCurrentPasswordIsRejected() throws Exception {
        String slug = uniqueSlug("pw");
        createInstitute(slug);
        Cookie session = login(slug, ownerEmail(slug), PASSWORD);

        mockMvc.perform(put("/api/auth/password").with(host(slug + ".localhost")).with(xsrf()).cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"nope\",\"newPassword\":\"new-password-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"));
    }

    @Test
    void postWithoutCsrfTokenIsRejected() throws Exception {
        String slug = uniqueSlug("csrf");
        createInstitute(slug);

        mockMvc.perform(post("/api/auth/login").with(host(slug + ".localhost"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"%s\",\"password\":\"%s\"}".formatted(ownerEmail(slug), PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void csrfHeaderThatDoesNotMatchTheCookieIsRejected() throws Exception {
        String slug = uniqueSlug("forged");
        createInstitute(slug);

        mockMvc.perform(post("/api/auth/login").with(host(slug + ".localhost"))
                        .cookie(new Cookie("XSRF-TOKEN", "real-token"))
                        .header("X-XSRF-TOKEN", "guessed-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"%s\",\"password\":\"%s\"}".formatted(ownerEmail(slug), PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Security token missing or expired. Please reload the page."));
    }

    @Test
    void csrfEndpointAlsoWorksOnThePlatformSiteForSignUp() throws Exception {
        mockMvc.perform(get("/api/auth/csrf").with(host("localhost")))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void csrfEndpointIssuesTheXsrfCookie() throws Exception {
        String slug = uniqueSlug("xsrf");
        createInstitute(slug);

        mockMvc.perform(get("/api/auth/csrf").with(host(slug + ".localhost")))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false));
    }

    @Test
    void protectedEndpointsNeedLogin() throws Exception {
        String slug = uniqueSlug("anon");
        createInstitute(slug);

        mockMvc.perform(get("/api/auth/me").with(host(slug + ".localhost")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Please log in"));
        mockMvc.perform(get("/api/auth/me").with(host(slug + ".localhost")).cookie(new Cookie(AuthCookies.NAME, "garbage")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicInstituteInfoIsAvailableBeforeLogin() throws Exception {
        String slug = uniqueSlug("pub");
        createInstitute(slug);

        mockMvc.perform(get("/api/institute").with(host(slug + ".localhost")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value(slug))
                .andExpect(jsonPath("$.name").value("Institute " + slug));
    }

    // ---- Sign-up rules ----

    @Test
    void takenSlugIs409() throws Exception {
        String slug = uniqueSlug("dup");
        signUp(slug).andExpect(status().isCreated());
        signUp(slug).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This address is already taken"));
    }

    @Test
    void reservedSlugIs400() throws Exception {
        signUp("admin").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This address is reserved"));
    }

    @Test
    void invalidSignUpReturnsFieldErrors() throws Exception {
        mockMvc.perform(post("/api/platform/institutes").with(host("localhost")).with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"instituteName\":\"\",\"slug\":\"Bad Slug!\",\"ownerName\":\"A\","
                                + "\"ownerEmail\":\"not-an-email\",\"ownerPassword\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.instituteName").exists())
                .andExpect(jsonPath("$.fieldErrors.slug").exists())
                .andExpect(jsonPath("$.fieldErrors.ownerEmail").exists())
                .andExpect(jsonPath("$.fieldErrors.ownerPassword").exists());
    }

    @Test
    void slugAvailabilityCheck() throws Exception {
        String slug = uniqueSlug("avail");
        mockMvc.perform(get("/api/platform/slug-available").param("slug", slug).with(host("localhost")))
                .andExpect(jsonPath("$.available").value(true));
        createInstitute(slug);
        mockMvc.perform(get("/api/platform/slug-available").param("slug", slug).with(host("localhost")))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.message").value("This address is already taken"));
        mockMvc.perform(get("/api/platform/slug-available").param("slug", "www").with(host("localhost")))
                .andExpect(jsonPath("$.available").value(false));
    }
}
