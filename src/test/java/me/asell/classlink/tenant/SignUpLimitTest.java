package me.asell.classlink.tenant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import me.asell.classlink.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** The sign-up endpoint with the real limit (app.signup-limit-per-day, default 10). */
class SignUpLimitTest extends IntegrationTest {

    // Documentation-only addresses (RFC 5737), so no other test's sign-ups count against them
    private static final String BUSY_IP = "203.0.113.77";
    private static final String OTHER_IP = "198.51.100.77";

    private ResultActions signUpFrom(String ip, String slug) throws Exception {
        String json = """
                {"instituteName":"Limit Test","slug":"%s","studentCodePrefix":"LT","ownerName":"Owner",
                 "ownerEmail":"owner@%s.lk","ownerPassword":"long-enough-password"}""".formatted(slug, slug);
        return mockMvc.perform(post("/api/platform/institutes").with(host("localhost")).with(xsrf())
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void eleventhSignUpFromOneIpIn24HoursGets429() throws Exception {
        for (int i = 0; i < 10; i++) {
            signUpFrom(BUSY_IP, uniqueSlug("lim")).andExpect(status().isCreated());
        }

        signUpFrom(BUSY_IP, uniqueSlug("lim"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value(
                        "Too many institutes were registered from your network today. Please try again tomorrow."));

        // Someone else is not affected
        signUpFrom(OTHER_IP, uniqueSlug("lim")).andExpect(status().isCreated());
    }
}
