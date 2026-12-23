package me.asell.classlink.tenant;

import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import me.asell.classlink.material.Material;
import me.asell.classlink.material.MaterialRepository;
import org.springframework.stereotype.Component;

/**
 * Deletes every row an institute owns. The only place that deletes tenant data in bulk; used by the
 * nightly demo rebuild (DemoDataService) and by the platform admin's "delete junk institute".
 */
@Component
public class InstituteEraser {

    /**
     * Every tenant entity, in an order that never breaks a foreign key (children first).
     * A new tenant table must be added here (InstituteEraserTest checks that none is missing).
     */
    public static final List<String> CLEAR_ORDER = List.of("AiDraft", "Notification", "Mark", "Paper", "Material",
            "Attendance", "CourseSession", "FeeInvoice", "Payment", "Enrollment", "Student", "CourseSchedule",
            "Course", "Hall", "AuditLog", "AppUser");

    private final EntityManager entityManager;
    private final MaterialRepository materialRepository;

    public InstituteEraser(EntityManager entityManager, MaterialRepository materialRepository) {
        this.entityManager = entityManager;
        this.materialRepository = materialRepository;
    }

    /**
     * Deletes all rows of the given institute. Call it inside a transaction running as that institute
     * ({@code TenantContext.runAs}), after {@code InstituteService.lockCurrent()}.
     * Returns the keys of its material files: delete those only after the transaction has committed,
     * so a failure keeps the files of the rows that are still there.
     */
    public List<String> deleteAllRows(Long instituteId) {
        List<String> fileKeys = new ArrayList<>(
                materialRepository.findAll().stream().map(Material::getStorageKey).toList());
        for (String entity : CLEAR_ORDER) {
            // Hibernate's @TenantId already limits a query to the current institute; the explicit
            // condition is a second guard, because these deletes would be costly to get wrong.
            entityManager.createQuery("delete from " + entity + " e where e.instituteId = :institute")
                    .setParameter("institute", instituteId)
                    .executeUpdate();
        }
        return fileKeys;
    }
}
