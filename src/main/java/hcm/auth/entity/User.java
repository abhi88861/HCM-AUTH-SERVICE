package hcm.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Platform user account (super admin) OR tenant user (ORG_ADMIN, HR, employee...).
 *
 * <p>UUID v7 PK via {@link BaseEntity}. The {@code tenant_id} FK column on this
 * row points back to {@link Tenant#getId()} for platform-side users; the value
 * is also captured into {@link BaseEntity#getTenantId()} (String form) so that
 * tenant-scoping queries can be reused across services.</p>
 */
@Entity
@Table(name = "users")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class User extends BaseEntity {

    /**
     * FK to the platform-side {@code tenants(id)} row. Stored as the raw UUID
     * here (matches the SQL column type); the related {@link Tenant} entity is
     * exposed lazily via {@link #tenant} for callers that need the full object.
     */
    @Column(name = "tenant_fk", columnDefinition = "uuid")
    private UUID tenantFk;

    /**
     * Lazy navigation property to the owning tenant. Marked {@code insertable
     * = false, updatable = false} — writes go through {@link #tenantFk}. Marked
     * {@link JsonIgnore} so accidental entity serialisation does not trigger a
     * lazy load + N+1 fetch.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_fk", insertable = false, updatable = false)
    private Tenant tenant;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(length = 20)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserSide side;

    @Enumerated(EnumType.STRING)
    @Column(name = "user_status", nullable = false, length = 30)
    @Builder.Default
    private UserStatus userStatus = UserStatus.ACTIVE;

    @Column(name = "email_verified")
    @Builder.Default
    private boolean emailVerified = false;

    @Column(name = "email_verified_at")
    private LocalDateTime emailVerifiedAt;

    @Column(name = "mfa_enabled", nullable = false)
    @Builder.Default
    private boolean mfaEnabled = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "mfa_method", nullable = false, length = 20)
    @Builder.Default
    private MfaMethod mfaMethod = MfaMethod.EMAIL;

    @Column(name = "mfa_secret", length = 100)
    private String mfaSecret;

    /** True only between TOTP setup and the first successful TOTP confirm. */
    @Column(name = "mfa_setup_pending", nullable = false)
    @Builder.Default
    private boolean mfaSetupPending = false;

    @Column(name = "backup_codes_json", columnDefinition = "TEXT")
    private String backupCodesJson;

    @Column(name = "failed_login_attempts", nullable = false)
    @Builder.Default
    private int failedLoginAttempts = 0;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "password_changed_at")
    private LocalDateTime passwordChangedAt;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    /**
     * Many-to-many through {@code user_roles} join table — kept EAGER because
     * {@code AuthResponse}/JWT building reads roles + permissions on nearly
     * every login response. Switching to LAZY would force an explicit fetch
     * join everywhere the user is loaded.
     */
    @JsonIgnore
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "user_roles",
        joinColumns = @JoinColumn(name = "user_id"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    @Builder.Default
    private Set<Role> roles = new HashSet<>();

    /** Returns the UUID PK of the owning tenant (null for platform-side users). */
    public UUID getTenantUuid() {
        return tenantFk;
    }

    public String getTenantName() {
        return tenant != null ? tenant.getName() : null;
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    /**
     * Returns the UUID PK from {@link BaseEntity}. Kept for legacy code that
     * referred to {@code getUuid()} pre-migration.
     */
    public java.util.UUID getUuid() {
        return getId();
    }

    public boolean isCurrentlyLocked() {
        return lockedUntil != null && LocalDateTime.now().isBefore(lockedUntil);
    }

    public enum UserStatus {
        ACTIVE, INACTIVE, LOCKED, PENDING_ACTIVATION
    }

    public enum UserSide {
        PLATFORM, TENANT
    }

    public enum MfaMethod {
        /** Existing email-OTP flow via OtpService. */
        EMAIL,
        /** RFC 6238 TOTP via authenticator app. */
        TOTP
    }
}
