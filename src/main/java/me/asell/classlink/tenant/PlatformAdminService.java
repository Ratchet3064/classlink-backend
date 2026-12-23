package me.asell.classlink.tenant;

import java.util.List;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.material.FileStorage;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.tenant.dto.InstituteSummary;
import me.asell.classlink.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The platform owner's tools for junk sign-ups: list every institute, delete one.
 * Only reachable from the server itself with the admin token (see AdminTokenFilter, admin.sh).
 * Each institute is read or deleted in its own transaction running as that institute, because a
 * Hibernate session keeps the tenant it was opened with.
 */
@Service
public class PlatformAdminService {

    private static final Logger log = LoggerFactory.getLogger(PlatformAdminService.class);

    private final InstituteRepository instituteRepository;
    private final InstituteService instituteService;
    private final InstituteEraser instituteEraser;
    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final FileStorage fileStorage;
    private final TransactionTemplate transactions;

    public PlatformAdminService(InstituteRepository instituteRepository, InstituteService instituteService,
                                InstituteEraser instituteEraser, UserRepository userRepository,
                                StudentRepository studentRepository, FileStorage fileStorage,
                                TransactionTemplate transactions) {
        this.instituteRepository = instituteRepository;
        this.instituteService = instituteService;
        this.instituteEraser = instituteEraser;
        this.userRepository = userRepository;
        this.studentRepository = studentRepository;
        this.fileStorage = fileStorage;
        this.transactions = transactions;
    }

    /** Every institute, oldest first, with how many users and students it has. */
    public List<InstituteSummary> list() {
        return instituteRepository.findAll(Sort.by("id")).stream()
                .map(institute -> TenantContext.runAs(institute.getId(), () -> transactions.execute(status ->
                        new InstituteSummary(institute.getId(), institute.getSlug(), institute.getName(),
                                institute.getCreatedAt(), institute.isDemo(), institute.isActive(),
                                userRepository.count(), studentRepository.count()))))
                .toList();
    }

    /**
     * Deletes an institute and everything in it, for good. {@code confirm} must repeat the slug, so a
     * typo can't delete the wrong one. The demo institutes are refused: they are rebuilt every night anyway.
     */
    public void delete(String slug, String confirm) {
        if (!slug.equals(confirm)) {
            throw new BadRequestException("Type the institute's address again to confirm");
        }
        Institute institute = instituteRepository.findBySlug(slug)
                .orElseThrow(() -> new NotFoundException("No institute with the address " + slug));
        if (institute.isDemo()) {
            throw new ConflictException("Demo institutes can't be deleted: turn APP_DEMO_DATA off instead");
        }
        Long id = institute.getId();
        List<String> fileKeys = TenantContext.runAs(id, () -> transactions.execute(status -> {
            instituteService.lockCurrent();
            List<String> keys = instituteEraser.deleteAllRows(id);
            instituteRepository.deleteById(id);
            return keys;
        }));
        // The files go only once the rows are gone (as in the demo rebuild)
        fileKeys.forEach(key -> fileStorage.delete(id, key));
        log.info("Institute {} (id {}) deleted by the platform admin", slug, id);
    }
}
