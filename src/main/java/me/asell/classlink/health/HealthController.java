package me.asell.classlink.health;

import java.sql.Connection;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public health check used by the frontend, nginx checks and after deployments.
 * Returns 200 when the app and the database are up, 503 when the database is down.
 * {@code version} is the git commit the image was built from ("dev" locally): the deploy script and
 * GitHub Actions compare it to the release they expect, to know the new version is really live.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final DataSource dataSource;
    private final String version;

    public HealthController(DataSource dataSource, @Value("${app.version:dev}") String version) {
        this.dataSource = dataSource;
        this.version = version;
    }

    @GetMapping
    public ResponseEntity<HealthResponse> health() {
        boolean dbUp = isDatabaseUp();
        HealthResponse body = new HealthResponse(dbUp ? "UP" : "DOWN", dbUp ? "UP" : "DOWN", version);
        HttpStatus status = dbUp ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).body(body);
    }

    private boolean isDatabaseUp() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(2); // seconds
        } catch (Exception e) {
            return false;
        }
    }

    public record HealthResponse(String status, String database, String version) {
    }
}
