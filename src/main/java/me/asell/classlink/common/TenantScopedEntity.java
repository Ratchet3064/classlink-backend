package me.asell.classlink.common;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import org.hibernate.annotations.TenantId;

/**
 * Base class for every entity that belongs to one institute.
 *
 * Because of {@link TenantId}, Hibernate automatically:
 *  - fills in institute_id on insert, from the current tenant (TenantContext), and
 *  - adds "where institute_id = :currentTenant" to every query it generates.
 * So code never sets or filters institute_id by hand.
 * (Native SQL is NOT filtered: never use native queries on tenant tables.)
 */
@MappedSuperclass
public abstract class TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "institute_id", nullable = false, updatable = false)
    private Long instituteId;

    public Long getId() {
        return id;
    }

    public Long getInstituteId() {
        return instituteId;
    }
}
