package me.asell.classlink.tenant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import me.asell.classlink.config.AdminTokenFilter;
import me.asell.classlink.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The platform owner's admin API, as admin.sh calls it (platform host, X-Admin-Token header). */
class PlatformAdminTest extends IntegrationTest {

    private static final String TOKEN = "test-admin-token"; // application-test.yml

    @Autowired
    InstituteRepository instituteRepository;

    private ResultActions list(String token) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/platform/admin/institutes").with(host("localhost"));
        if (token != null) {
            request.header(AdminTokenFilter.HEADER, token);
        }
        return mockMvc.perform(request);
    }

    private ResultActions deleteInstitute(String slug, String confirm) throws Exception {
        return mockMvc.perform(delete("/api/platform/admin/institutes/" + slug).param("confirm", confirm)
                .with(host("localhost")).header(AdminTokenFilter.HEADER, TOKEN));
    }

    private static String bySlug(String slug) {
        return "$[?(@.slug == '" + slug + "')]";
    }

    @Test
    void needsTheToken() throws Exception {
        list(null).andExpect(status().isUnauthorized());
        list("wrong-token").andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/platform/admin/institutes/x").param("confirm", "x").with(host("localhost")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void doesNotExistOnAnInstituteHost() throws Exception {
        String slug = uniqueSlug("own");
        createInstitute(slug);
        Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
        // TenantFilter: platform paths are only served on the platform host
        getAs(slug, owner, "/api/platform/admin/institutes").andExpect(status().isNotFound());
    }

    @Test
    void listsInstitutesWithTheirCounts() throws Exception {
        String slug = uniqueSlug("list");
        createInstitute(slug);
        Cookie owner = login(slug, ownerEmail(slug), PASSWORD);
        registerStudent(slug, owner, "Kamal Silva").andExpect(status().isCreated());

        list(TOKEN).andExpect(status().isOk())
                .andExpect(jsonPath(bySlug(slug) + ".students").value(1))
                .andExpect(jsonPath(bySlug(slug) + ".demo").value(false))
                .andExpect(jsonPath(bySlug(slug) + ".active").value(true));
    }

    @Test
    void deleteNeedsTheSlugTypedAgainAndAnExistingInstitute() throws Exception {
        String slug = uniqueSlug("typo");
        createInstitute(slug);

        deleteInstitute(slug, slug + "x").andExpect(status().isBadRequest());
        deleteInstitute("none-" + slug, "none-" + slug).andExpect(status().isNotFound());
        list(TOKEN).andExpect(jsonPath(bySlug(slug)).isNotEmpty());
    }

    @Test
    void demoInstitutesAreRefused() throws Exception {
        Institute demo = new Institute(uniqueSlug("demo"), "Fake demo", "FD");
        demo.markAsDemo();
        instituteRepository.save(demo);

        deleteInstitute(demo.getSlug(), demo.getSlug())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Demo institutes can't be deleted: turn APP_DEMO_DATA off instead"));
    }

    @Test
    void deleteRemovesTheInstituteAndFreesItsAddress() throws Exception {
        String slug = uniqueSlug("junk");
        createInstitute(slug);
        login(slug, ownerEmail(slug), PASSWORD);

        deleteInstitute(slug, slug).andExpect(status().isNoContent());

        list(TOKEN).andExpect(jsonPath(bySlug(slug)).isEmpty());
        mockMvc.perform(get("/api/institute").with(host(slug + ".localhost"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/platform/slug-available").param("slug", slug).with(host("localhost")))
                .andExpect(jsonPath("$.available").value(true));
    }
}
