package me.asell.classlink.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import me.asell.classlink.common.ApiErrorWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Plain unit test of the filter: no Spring context. */
class AdminTokenFilterTest {

    private final ApiErrorWriter errorWriter = new ApiErrorWriter(new ObjectMapper());

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletResponse run(String configuredToken, String path, String sentToken) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        if (sentToken != null) {
            request.addHeader(AdminTokenFilter.HEADER, sentToken);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        new AdminTokenFilter(configuredToken, errorWriter).doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void withNoTokenConfiguredTheAdminApiDoesNotExist() throws Exception {
        assertThat(run("", "/api/platform/admin/institutes", "anything").getStatus()).isEqualTo(404);
        assertThat(run(null, "/api/platform/admin/institutes", null).getStatus()).isEqualTo(404);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void theRightTokenGivesThePlatformAdminRole() throws Exception {
        run("s3cret-token", "/api/platform/admin/institutes", "s3cret-token");

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getAuthorities()).extracting(Object::toString)
                .containsExactly("ROLE_PLATFORM_ADMIN");
    }

    @Test
    void aWrongOrMissingTokenGivesNothing() throws Exception {
        run("s3cret-token", "/api/platform/admin/institutes", "s3cret-tokeX");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        run("s3cret-token", "/api/platform/admin/institutes", null);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void otherPathsAreLeftAlone() throws Exception {
        // Even the right token does nothing outside the admin API, and no token config is no 404 there
        run("s3cret-token", "/api/courses", "s3cret-token");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(run("", "/api/platform/institutes", null).getStatus()).isEqualTo(200);
    }
}
