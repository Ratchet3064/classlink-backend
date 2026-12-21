package me.asell.classlink.config;

import me.asell.classlink.tenant.TenantIdResolver;
import org.hibernate.cfg.AvailableSettings;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Tells Hibernate to use our TenantIdResolver to find the current institute. */
@Configuration
public class JpaConfig {

    @Bean
    HibernatePropertiesCustomizer tenantIdResolverCustomizer(TenantIdResolver resolver) {
        return properties -> properties.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, resolver);
    }
}
