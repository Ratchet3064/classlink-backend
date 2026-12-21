package me.asell.classlink;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import me.asell.classlink.support.IntegrationTest;
import org.junit.jupiter.api.Test;

/** The whole app starts against real MySQL, Flyway runs, and the health endpoint answers. */
class ApplicationIntegrationTest extends IntegrationTest {

    @Test
    void healthEndpointReportsDatabaseUpOnAnyHost() throws Exception {
        for (String host : new String[] {"localhost", "anything.localhost", "127.0.0.1"}) {
            mockMvc.perform(get("/api/health").with(host(host)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.database").value("UP"));
        }
    }
}
