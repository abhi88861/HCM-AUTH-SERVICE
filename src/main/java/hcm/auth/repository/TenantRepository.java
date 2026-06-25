package hcm.auth.repository;

import hcm.auth.entity.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

public interface TenantRepository extends JpaRepository<Tenant, UUID>,
        JpaSpecificationExecutor<Tenant> {

    /** Legacy accessor — delegates to {@link #findById(Object)}. */
    default Optional<Tenant> findByUuid(UUID id) { return findById(id); }

    Optional<Tenant> findBySlug(String slug);
    Optional<Tenant> findBySubdomain(String subdomain);

    boolean existsByEmail(String email);
    boolean existsBySlug(String slug);
    boolean existsBySubdomainIgnoreCase(String subdomain);

    long countByTenantStatus(Tenant.TenantStatus status);

    /** Legacy alias — pre-UUID-v7 code called this. */
    default long countByStatus(Tenant.TenantStatus status) { return countByTenantStatus(status); }
}
