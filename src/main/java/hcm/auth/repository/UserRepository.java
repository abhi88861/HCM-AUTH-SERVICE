package hcm.auth.repository;

import hcm.auth.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** Legacy accessor — delegates to {@link #findById(Object)}. */
    default Optional<User> findByUuid(UUID id) { return findById(id); }

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    @Query("SELECT u FROM User u WHERE u.email = :email AND u.side = 'TENANT'")
    Optional<User> findTenantUserByEmail(@Param("email") String email);

    @Query("SELECT u FROM User u WHERE u.email = :email AND u.side = 'PLATFORM'")
    Optional<User> findPlatformUserByEmail(@Param("email") String email);

    @Query("SELECT COUNT(u) > 0 FROM User u JOIN u.roles r WHERE r.code = 'SUPER_ADMIN'")
    boolean superAdminExists();

    @Query("SELECT COUNT(u) FROM User u JOIN u.roles r WHERE r.id = :roleId")
    long countByRoleId(@Param("roleId") UUID roleId);

    /** Legacy alias for {@link #countByRoleId(UUID)}. */
    default long countByRoleUuid(UUID roleId) { return countByRoleId(roleId); }

    @Query("SELECT t.plan FROM Tenant t WHERE t.id = :tenantId")
    Optional<String> findTenantPlanByTenantId(@Param("tenantId") UUID tenantId);

    /**
     * First ACTIVE TENANT_ADMIN user for a tenant (used by trial reminder + billing alerts).
     */
    @Query("""
        SELECT u FROM User u JOIN u.roles r
        WHERE u.tenantFk     = :tenantId
          AND r.code         = 'TENANT_ADMIN'
          AND u.userStatus   = hcm.auth.entity.User.UserStatus.ACTIVE
        ORDER BY u.createdAt ASC
        LIMIT 1
    """)
    Optional<User> findOrgAdminForTenant(@Param("tenantId") UUID tenantId);

    /**
     * Look up a user by the employee UUID that provisioned it (SRS §16 lifecycle).
     * Used by {@code AuthKafkaConsumers} on EMPLOYEE_TERMINATED / EMPLOYEE_REHIRED.
     */
    @Query("""
        SELECT u FROM User u
        WHERE u.employeeFk = :employeeUuid
          AND u.tenantFk   = :tenantFk
    """)
    Optional<User> findByEmployeeAndTenant(
            @Param("employeeUuid") UUID employeeUuid,
            @Param("tenantFk")     UUID tenantFk);

    /**
     * Bulk-increment token_version for every user in a tenant.
     * Used on TENANT_SUSPENDED / SUBSCRIPTION_EXPIRED to invalidate all in-flight
     * JWTs without deleting anything. Returns rows affected.
     */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE User u SET u.tokenVersion = u.tokenVersion + 1 WHERE u.tenantFk = :tenantFk")
    int bumpTokenVersionForTenant(@Param("tenantFk") UUID tenantFk);

    /**
     * Users whose password will expire within the given window.
     * Powers {@code PasswordExpiryJob}.
     */
    List<User> findByPasswordExpiresAtBetween(LocalDateTime start, LocalDateTime end);

    /**
     * Paginated tenant-scoped user search — powers the tenant-admin Users page.
     * Filters are all optional and case-insensitive on the string columns.
     */
    @Query("""
        SELECT DISTINCT u FROM User u LEFT JOIN u.roles r
        WHERE u.tenantFk = :tenantFk
          AND (:roleCode IS NULL OR r.code = :roleCode)
          AND (:status   IS NULL OR u.userStatus = :status)
          AND (:search   IS NULL
               OR LOWER(u.email)      LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(u.firstName)  LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(u.lastName)   LIKE LOWER(CONCAT('%', :search, '%')))
    """)
    Page<User> searchByTenant(
            @Param("tenantFk") UUID tenantFk,
            @Param("roleCode") String roleCode,
            @Param("status")   User.UserStatus status,
            @Param("search")   String search,
            Pageable pageable);
}