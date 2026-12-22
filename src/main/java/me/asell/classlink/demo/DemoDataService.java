package me.asell.classlink.demo;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import me.asell.classlink.material.FileStorage;
import me.asell.classlink.material.Material;
import me.asell.classlink.material.MaterialRepository;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteRepository;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates and rebuilds the public demo institutes (Vertex Academy, Prism Tuition).
 * Only ever touches an institute that has one of the demo slugs AND demo = true: a normal institute
 * is never cleared, whatever its name.
 */
@Service
public class DemoDataService {

    public static final String VERTEX_SLUG = "vertex";
    public static final String PRISM_SLUG = "prism";

    /**
     * Every tenant entity, in an order that never breaks a foreign key (children first).
     * A new tenant table must be added here, or rebuilding the demo fails on its foreign key.
     */
    static final List<String> CLEAR_ORDER = List.of("AiDraft", "Notification", "Mark", "Paper", "Material",
            "Attendance", "CourseSession", "FeeInvoice", "Payment", "Enrollment", "Student", "CourseSchedule",
            "Course", "Hall", "AuditLog", "AppUser");

    private static final Logger log = LoggerFactory.getLogger(DemoDataService.class);

    private final InstituteRepository instituteRepository;
    private final InstituteService instituteService;
    private final MaterialRepository materialRepository;
    private final FileStorage fileStorage;
    private final DemoBuilder demoBuilder;
    private final EntityManager entityManager;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public DemoDataService(InstituteRepository instituteRepository, InstituteService instituteService,
                           MaterialRepository materialRepository, FileStorage fileStorage, DemoBuilder demoBuilder,
                           EntityManager entityManager, TransactionTemplate transactions, Clock clock) {
        this.instituteRepository = instituteRepository;
        this.instituteService = instituteService;
        this.materialRepository = materialRepository;
        this.fileStorage = fileStorage;
        this.demoBuilder = demoBuilder;
        this.entityManager = entityManager;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** On start: builds each demo institute that doesn't exist yet. */
    public void createMissing() {
        for (DemoPlan plan : DemoPlans.all()) {
            if (!instituteRepository.existsBySlug(plan.slug())) {
                rebuild(plan, LocalDateTime.now(clock));
            }
        }
    }

    /** Every night: both demo institutes from scratch, with dates relative to today. */
    public void rebuildAll() {
        rebuildAll(LocalDateTime.now(clock));
    }

    /** The same, as seen from the given moment (tests pass a fixed one). */
    public void rebuildAll(LocalDateTime now) {
        for (DemoPlan plan : DemoPlans.all()) {
            rebuild(plan, now);
        }
    }

    /**
     * Clears and builds one demo institute in ONE transaction: if building fails, the old data stays.
     * Like sign-up, the institute row is saved first (it isn't tenant-scoped), then the work runs as that tenant.
     */
    void rebuild(DemoPlan plan, LocalDateTime now) {
        Institute institute = instituteRepository.findBySlug(plan.slug()).orElse(null);
        if (institute == null) {
            institute = new Institute(plan.slug(), plan.name(), plan.codePrefix());
            institute.markAsDemo();
            institute = instituteRepository.save(institute);
        } else if (!institute.isDemo()) {
            log.warn("Institute {} is not a demo institute: not rebuilt", plan.slug());
            return;
        }
        Long id = institute.getId();
        long started = System.currentTimeMillis();
        List<String> oldFiles = TenantContext.runAs(id, () -> transactions.execute(status -> {
            List<String> keys = clear(id);
            demoBuilder.build(plan, now);
            return keys;
        }));
        // The old files go only once the new data is saved (a failed rebuild keeps the old materials).
        oldFiles.forEach(key -> fileStorage.delete(id, key));
        log.info("Demo institute {} rebuilt in {} ms", plan.slug(), System.currentTimeMillis() - started);
    }

    /** Deletes every row of the current demo institute and returns its material files' keys. */
    private List<String> clear(Long instituteId) {
        Institute institute = instituteService.lockCurrent();
        List<String> keys = new ArrayList<>(materialRepository.findAll().stream().map(Material::getStorageKey).toList());
        for (String entity : CLEAR_ORDER) {
            // Hibernate's @TenantId already limits a query to the current institute; the explicit
            // condition is a second guard, because these deletes would be costly to get wrong.
            entityManager.createQuery("delete from " + entity + " e where e.instituteId = :institute")
                    .setParameter("institute", instituteId)
                    .executeUpdate();
        }
        institute.resetCounters();
        return keys;
    }
}
