package hcm.auth.repository;

import hcm.auth.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** Legacy accessor — delegates to {@link #findById(Object)}. */
    default Optional<User> findByUuid(UUID id) { return findById(id); }

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    // Find tenant user by email
    @Query("SELECT u FROM User u WHERE u.email = :email AND u.side = 'TENANT'")
    Optional<User> findTenantUserByEmail(@Param("email") String email);

    // Find platform user by email
    @Query("SELECT u FROM User u WHERE u.email = :email AND u.side = 'PLATFORM'")
    Optional<User> findPlatformUserByEmail(@Param("email") String email);

    // Check super admin exists
    @Query("SELECT COUNT(u) > 0 FROM User u JOIN u.roles r WHERE r.name = 'ROLE_SUPER_ADMIN'")
    boolean superAdminExists();

    @Query("SELECT COUNT(u) FROM User u JOIN u.roles r WHERE r.id = :roleId")
    long countByRoleId(@Param("roleId") UUID roleId);

    /** Legacy alias for {@link #countByRoleId(UUID)}. */
    default long countByRoleUuid(UUID roleId) { return countByRoleId(roleId); }

    @Query("SELECT t.plan FROM Tenant t WHERE t.id = :tenantId")
    Optional<String> findTenantPlanByTenantId(@Param("tenantId") UUID tenantId);

    /**
     * First ACTIVE ORG_ADMIN user for a tenant (used by trial reminder + billing alerts).
     */
    @Query("""
        SELECT u FROM User u JOIN u.roles r
        WHERE u.tenantFk     = :tenantId
          AND r.name         = 'ROLE_ORG_ADMIN'
          AND u.userStatus   = hcm.auth.entity.User.UserStatus.ACTIVE
        ORDER BY u.createdAt ASC
        LIMIT 1
    """)
    Optional<User> findOrgAdminForTenant(@Param("tenantId") UUID tenantId);
}
