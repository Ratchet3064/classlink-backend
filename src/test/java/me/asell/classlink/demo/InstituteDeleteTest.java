package me.asell.classlink.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import me.asell.classlink.config.AdminTokenFilter;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteEraser;
import me.asell.classlink.tenant.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deleting a junk institute removes every row and file it has, and nothing of anyone else's.
 * The institute is filled by the demo builder (Vertex's 26 weeks), so every table has rows.
 * It lives in this package because the demo plans are package-private.
 */
class InstituteDeleteTest extends IntegrationTest {

    @Autowired
    DemoBuilder demoBuilder;

    @Autowired
    EntityManager entityManager;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    Clock clock;

    @Value("${app.upload-dir}")
    String uploadDir;

    /** Rows per tenant entity of one institute. */
    private Map<String, Long> rowCounts(Long instituteId) {
        return TenantContext.runAs(instituteId, () -> transactions.execute(status -> {
            Map<String, Long> counts = new LinkedHashMap<>();
            for (String entity : InstituteEraser.CLEAR_ORDER) {
                counts.put(entity, entityManager
                        .createQuery("select count(e) from " + entity + " e where e.instituteId = :id", Long.class)
                        .setParameter("id", instituteId).getSingleResult());
            }
            return counts;
        }));
    }

    private long filesOf(Long instituteId) throws IOException {
        Path folder = Path.of(uploadDir).toAbsolutePath().resolve(instituteId.toString());
        if (!Files.exists(folder)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.count();
        }
    }

    @Test
    void deletesEveryRowAndFileOfThatInstituteOnly() throws Exception {
        // A normal (not demo) institute full of data, and a neighbour with a student
        Institute junk = createInstitute(uniqueSlug("junk"));
        LocalDateTime now = LocalDateTime.now(clock);
        TenantContext.runAs(junk.getId(), () -> transactions.execute(status -> {
            demoBuilder.build(DemoPlans.vertex(), now);
            return null;
        }));
        String neighbour = uniqueSlug("next");
        Institute other = createInstitute(neighbour);
        registerStudent(neighbour, login(neighbour, ownerEmail(neighbour), PASSWORD), "Kamal Silva")
                .andExpect(status().isCreated());

        Map<String, Long> before = rowCounts(junk.getId());
        Map<String, Long> otherBefore = rowCounts(other.getId());
        assertThat(before).allSatisfy((entity, count) -> assertThat(count).as(entity).isPositive());
        assertThat(filesOf(junk.getId())).isPositive();

        mockMvc.perform(delete("/api/platform/admin/institutes/" + junk.getSlug())
                        .param("confirm", junk.getSlug())
                        .with(host("localhost")).header(AdminTokenFilter.HEADER, "test-admin-token"))
                .andExpect(status().isNoContent());

        assertThat(rowCounts(junk.getId())).allSatisfy((entity, count) -> assertThat(count).as(entity).isZero());
        assertThat(filesOf(junk.getId())).isZero();
        assertThat(rowCounts(other.getId())).isEqualTo(otherBefore);
    }
}
