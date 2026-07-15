package hcm.auth.repository;

import hcm.auth.entity.Tenant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface TenantRepository extends JpaRepository<Tenant, UUID>,
        JpaSpecificationExecutor<Tenant> {

    /** Legacy accessor — delegates to {@link #findById(Object)}. */
    default Optional<Tenant> findByUuid(UUID id) { return findById(id); }

    Optional<Tenant> findBySlug(String slug);
    Optional<Tenant> findBySubdomain(String subdomain);
    Optional<Tenant> findBySchemaName(String schemaName);

    boolean existsByEmail(String email);
    boolean existsBySlug(String slug);
    boolean existsBySubdomainIgnoreCase(String subdomain);

    long countByTenantStatus(Tenant.TenantStatus status);

    /** Legacy alias — pre-UUID-v7 code called this. */
    default long countByStatus(Tenant.TenantStatus status) {
        return countByTenantStatus(status);
    }

    // ─── added to eliminate .findAll() scans (see fix note) ──────────────────

    /**
     * Count tenants in TRIAL status whose trial ends before the given cutoff.
     * Replaces {@code findAll().stream().filter(...)} in PlatformAdminService.
     */
    @Query("""
            SELECT COUNT(t) FROM Tenant t
            WHERE t.tenantStatus = hcm.auth.entity.Tenant$TenantStatus.TRIAL
              AND t.trialEndsAt IS NOT NULL
              AND t.trialEndsAt < :cutoff
            """)
    long countTrialsExpiringBefore(@Param("cutoff") LocalDateTime cutoff);

    /**
     * Paged stream of TRIAL tenants — used by the daily reminder job.
     * Paged rather than {@code findAll()} to avoid loading every tenant into
     * memory once the platform grows past a few hundred.
     */
    @Query("""
            SELECT t FROM Tenant t
            WHERE t.tenantStatus = hcm.auth.entity.Tenant$TenantStatus.TRIAL
              AND t.trialEndsAt IS NOT NULL
              AND t.trialEndsAt >= :windowStart
              AND t.trialEndsAt <= :windowEnd
            """)
    Page<Tenant> findTrialsEndingBetween(@Param("windowStart") LocalDateTime windowStart,
                                         @Param("windowEnd")   LocalDateTime windowEnd,
                                         Pageable pageable);
}