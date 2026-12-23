package me.asell.classlink.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Plain unit test with a mocked database: no Spring, no Docker. */
class HealthControllerTest {

    private final DataSource dataSource = mock(DataSource.class);
    private final HealthController controller = new HealthController(dataSource, "abc1234");

    @Test
    void returnsUpWhenDatabaseIsReachable() throws Exception {
        Connection connection = mock(Connection.class);
        when(connection.isValid(anyInt())).thenReturn(true);
        when(dataSource.getConnection()).thenReturn(connection);

        ResponseEntity<HealthController.HealthResponse> response = controller.health();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().database()).isEqualTo("UP");
        assertThat(response.getBody().version()).isEqualTo("abc1234");
    }

    @Test
    void returns503WhenDatabaseIsDown() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("connection refused"));

        ResponseEntity<HealthController.HealthResponse> response = controller.health();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody().database()).isEqualTo("DOWN");
    }
}
