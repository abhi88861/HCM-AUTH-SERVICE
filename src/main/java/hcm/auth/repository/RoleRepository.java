package hcm.auth.repository;

import hcm.auth.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<Role, UUID> {

    /** Legacy accessor — delegates to {@link #findById(Object)}. */
    default Optional<Role> findByUuid(UUID id) { return findById(id); }

    /** Legacy alias — pre-UUID-v7 callers used "tenantId" but column is tenant_fk. */
    default List<Role> findByTenantIdAndSystemFalse(UUID tenantId) {
        return findByTenantFkAndSystemFalse(tenantId);
    }

    /** Legacy alias. */
    default boolean existsByNameAndTenantId(String name, UUID tenantId) {
        return existsByNameAndTenantFk(name, tenantId);
    }

    // Find system role by name (tenantFk is null for system roles)
    Optional<Role> findByName(String name);

    /** Find role by its machine-readable code (spec §7). Preferred over
     *  {@link #findByName(String)} which returns the human-readable label. */
    Optional<Role> findByCode(String code);

    /** Find role by code within a specific tenant (or system-role if tenantFk is null). */
    Optional<Role> findByCodeAndTenantFk(String code, UUID tenantFk);

    /**
     * Get ALL roles available to a tenant — system roles (is_system=true,
     * tenantFk=null) and this tenant's custom roles. Excludes soft-deleted.
     */
    @Query("""
        SELECT r FROM Role r
        WHERE (r.system = true OR r.tenantFk = :tenantId)
          AND r.isDeleted = false
        ORDER BY r.system DESC, r.name ASC
    """)
    List<Role> findAllForTenant(@Param("tenantId") UUID tenantId);

    // Get only system roles (available to all tenants)
    List<Role> findBySystemTrue();

    // Get only this tenant's custom roles
    List<Role> findByTenantFkAndSystemFalse(UUID tenantId);

    // Check if custom role name already exists for this tenant
    boolean existsByNameAndTenantFk(String name, UUID tenantId);

    // Get system roles available for a specific plan
    @Query("SELECT r FROM Role r WHERE r.system = true AND r.name IN :roleNames ORDER BY r.name ASC")
    List<Role> findSystemRolesByNames(@Param("roleNames") List<String> roleNames);
}
