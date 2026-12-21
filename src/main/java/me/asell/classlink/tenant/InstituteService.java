package me.asell.classlink.tenant;

import java.util.Locale;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.tenant.dto.SignUpRequest;
import me.asell.classlink.tenant.dto.SlugCheckResponse;
import me.asell.classlink.user.Role;
import me.asell.classlink.user.UserService;
import org.springframework.stereotype.Service;

@Service
public class InstituteService {

    private final InstituteRepository instituteRepository;
    private final UserService userService;

    public InstituteService(InstituteRepository instituteRepository, UserService userService) {
        this.instituteRepository = instituteRepository;
        this.userService = userService;
    }

    public SlugCheckResponse checkSlug(String rawSlug) {
        String slug = rawSlug.trim().toLowerCase(Locale.ROOT);
        if (!slug.matches(SignUpRequest.SLUG_PATTERN)) {
            return new SlugCheckResponse(false, "Use 3 to 31 lowercase letters or digits, with single hyphens between them");
        }
        if (ReservedSlugs.isReserved(slug)) {
            return new SlugCheckResponse(false, "This address is reserved");
        }
        if (instituteRepository.existsBySlug(slug)) {
            return new SlugCheckResponse(false, "This address is already taken");
        }
        return new SlugCheckResponse(true, null);
    }

    /**
     * Creates an institute and its OWNER account.
     *
     * Deliberately NOT one @Transactional method: Hibernate fixes a session's tenant when the
     * session opens, and the new institute's id doesn't exist yet at that point. So:
     *   step 1 saves the institute (institute is not tenant-scoped),
     *   step 2 switches TenantContext to the new id and creates the owner in a new transaction,
     *          so Hibernate stamps the owner with the right institute_id.
     * If step 2 fails, step 1 is undone by deleting the institute.
     */
    public Institute signUp(SignUpRequest request) {
        // The slug format is already checked by @Valid on SignUpRequest.
        String slug = request.slug().trim().toLowerCase(Locale.ROOT);
        if (ReservedSlugs.isReserved(slug)) {
            throw new BadRequestException("This address is reserved");
        }
        if (instituteRepository.existsBySlug(slug)) {
            throw new ConflictException("This address is already taken");
        }

        Institute institute = instituteRepository.save(
                new Institute(slug, request.instituteName().trim(), request.studentCodePrefix()));
        try {
            TenantContext.runAs(institute.getId(), () -> userService.createUser(
                    request.ownerName(), request.ownerEmail(), request.ownerPassword(), Role.OWNER));
        } catch (RuntimeException e) {
            instituteRepository.delete(institute);
            throw e;
        }
        return institute;
    }

    public Institute getCurrent() {
        Long id = TenantContext.get();
        if (id == null) {
            throw new NotFoundException("Institute not found");
        }
        return instituteRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Institute not found"));
    }
}
