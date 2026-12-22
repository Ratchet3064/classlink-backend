package me.asell.classlink.tenant;

import me.asell.classlink.common.ConflictException;
import org.springframework.stereotype.Component;

/**
 * Stops changes that would lock visitors out of a public demo institute (passwords, deactivating
 * logins). Everything else may be changed there: the nightly rebuild undoes it.
 * A separate class because UserService can't use InstituteService (that one already uses UserService).
 */
@Component
public class DemoGuard {

    private final InstituteRepository instituteRepository;

    public DemoGuard(InstituteRepository instituteRepository) {
        this.instituteRepository = instituteRepository;
    }

    public void requireNotDemo() {
        Long id = TenantContext.get();
        boolean demo = id != null && instituteRepository.findById(id).map(Institute::isDemo).orElse(false);
        if (demo) {
            throw new ConflictException("Not possible in the demo institute");
        }
    }
}
