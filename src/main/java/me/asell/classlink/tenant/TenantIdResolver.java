package me.asell.classlink.tenant;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.stereotype.Component;

/**
 * Hibernate asks this class "which tenant?" every time it opens a session. The answer is used
 * for all @TenantId entities in that session: as the filter value in queries and as the
 * institute_id of new rows. Registered with Hibernate in config/JpaConfig.
 */
@Component
public class TenantIdResolver implements CurrentTenantIdentifierResolver<Long> {

    /**
     * Used when there is no institute (platform site, background work). No institute has id 0,
     * so queries on tenant tables return nothing instead of everything: safe by default.
     */
    public static final Long NO_TENANT = 0L;

    @Override
    public Long resolveCurrentTenantIdentifier() {
        Long id = TenantContext.get();
        return id != null ? id : NO_TENANT;
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return false;
    }
}
