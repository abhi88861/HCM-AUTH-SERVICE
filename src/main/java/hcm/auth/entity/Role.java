package hcm.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.auth.commons.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * RBAC role row — system role (seeded once, {@code is_system=true}) or custom
 * tenant role ({@code is_system=false}, {@link BaseEntity#getTenantId()} set).
 *
 * <p>Examples:</p>
 * <ul>
 *   <li>System: HR_MANAGER, EMPLOYEE, MANAGER</li>
 *   <li>Custom: "Senior Payroll Analyst" (Acme Corp only)</li>
 * </ul>
 */
@Entity
@Table(name = "roles",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_roles_tenant_fk_code",
        columnNames = {"tenant_fk", "code"}
    ),
    indexes = {
        @Index(name = "idx_roles_tenant_fk", columnList = "tenant_fk"),
        @Index(name = "idx_roles_is_system", columnList = "is_system")
    })
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class Role extends BaseEntity {

    /**
     * Human-readable label — spec §7 examples: "Human Resources Manager",
     * "Senior Payroll Analyst". Editable in the tenant UI.
     */
    @Column(nullable = false, length = 200)
    private String name;

    /**
     * Machine identifier — spec §7 examples: {@code TENANT_ADMIN},
     * {@code HR_MANAGER}, {@code EMPLOYEE}. Uppercase, no spaces, used by
     * JWT authority strings and {@code @PreAuthorize} checks. Unique within
     * a tenant (or globally for {@code isSystem} rows where
     * {@link #tenantFk} is null).
     */
    @Column(nullable = false, length = 100)
    private String code;

    @Column(length = 500)
    private String description;

    /**
     * TRUE  = platform-defined system role (cannot be deleted by tenant)
     * FALSE = custom role created by tenant admin
     */
    @Column(name = "is_system", nullable = false)
    @Builder.Default
    private boolean system = false;

    /**
     * NULL for system roles (shared across all tenants); set to the tenant's
     * UUID for custom roles (isolated per tenant). Distinct from
     * {@link BaseEntity#getTenantId()} which is the schema-name string used by
     * the multi-tenancy router.
     */
    @Column(name = "tenant_fk", columnDefinition = "uuid")
    private UUID tenantFk;

    /**
     * Permissions assigned to this role. EAGER because the JWT builder folds
     * them into the access token on every login; LAZY would force a fetch
     * join on every {@code user.getRoles().stream()...} call.
     */
    @JsonIgnore
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "role_permissions",
        joinColumns = @JoinColumn(name = "role_id"),
        inverseJoinColumns = @JoinColumn(name = "permission_id")
    )
    @Builder.Default
    private Set<Permission> permissions = new HashSet<>();

    /** True if this is a custom role (has tenant scope). */
    public boolean isCustomRole() {
        return !system && tenantFk != null;
    }

    /** Legacy accessor — delegates to {@link hcm.auth.commons.entity.BaseEntity#getId()}. */
    public java.util.UUID getUuid() { return getId(); }
}
