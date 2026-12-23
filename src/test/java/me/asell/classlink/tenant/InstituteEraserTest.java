package me.asell.classlink.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.EntityType;
import java.util.Set;
import java.util.stream.Collectors;
import me.asell.classlink.common.TenantScopedEntity;
import me.asell.classlink.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class InstituteEraserTest extends IntegrationTest {

    @Autowired
    EntityManager entityManager;

    @Test
    void clearOrderListsEveryTenantEntity() {
        Set<String> tenantEntities = entityManager.getMetamodel().getEntities().stream()
                .filter(type -> TenantScopedEntity.class.isAssignableFrom(type.getJavaType()))
                .map(EntityType::getName)
                .collect(Collectors.toSet());

        // A tenant table missing here would make deleting an institute (and the demo rebuild) fail
        assertThat(InstituteEraser.CLEAR_ORDER).containsExactlyInAnyOrderElementsOf(tenantEntities);
    }
}
