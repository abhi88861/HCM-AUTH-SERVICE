package hcm.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.auth.commons.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Platform user account (super admin) OR tenant user (ORG_ADMIN, HR, employee...).
 *
 * <p>UUID v7 PK via {@link BaseEntity}. The {@code tenant_fk} column points back
 * to {@link Tenant#getId()} for tenant users; platform users have {@code null}.</p>
 *
 * <p><b>New fields (2026-07 rev):</b> {@code employeeFk}, {@code tokenVersion},
 * {@code isFirstLogin}, {@code passwordExpiresAt} — added to support the
 * employee-lifecycle wiring in {@code AuthKafkaConsumers}, session revocation
 * via {@code TenantSessionRevoker}, and the first-login password-reset flow
 * (SRS §14/§16).</p>
 */
@Entity
@Table(name = "users")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class User extends BaseEntity {

    /** FK to platform-side {@code tenants(id)} — null for PLATFORM users. */
    @Column(name = "tenant_fk", columnDefinition = "uuid")
    private UUID tenantFk;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_fk", insertable = false, updatable = false)
    private Tenant tenant;

    /**
     * FK to the employee-service {@code employees.id} that provisioned this user.
     * Set on EMPLOYEE_CREATED, used by EMPLOYEE_TERMINATED / EMPLOYEE_REHIRED
     * flows in {@code AuthKafkaConsumers}. Null for admins created without an
     * employee record (super admin, tenant admin created at signup).
     */
    @Column(name = "employee_fk", columnDefinition = "uuid")
    private UUID employeeFk;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(name = "password_hash", length = 255)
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

    /**
     * Set from the tenant's Company Settings password-expiry policy. Used by
     * {@code PasswordExpiryJob} to fire reminders and by {@code AuthServiceImpl}
     * to force reset on login. Null = never expires.
     */
    @Column(name = "password_expires_at")
    private LocalDateTime passwordExpiresAt;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    /**
     * True until the user has successfully changed their default password.
     * SRS §14 mandates the reset on first login. Flipped to false by the
     * password-change endpoint.
     */
    @Column(name = "is_first_login", nullable = false)
    @Builder.Default
    private Boolean isFirstLogin = false;

    /**
     * Bumped on:
     * <ul>
     *   <li>Logout-all-devices (SRS §14)</li>
     *   <li>TENANT_SUSPENDED / SUBSCRIPTION_EXPIRED (bulk-bumped for whole tenant)</li>
     *   <li>EMPLOYEE_TERMINATED (single user)</li>
     * </ul>
     * The JWT includes this as a claim; {@code JwtTokenValidator} rejects any
     * request whose token claim doesn't match the current DB value.
     */
    @Column(name = "token_version", nullable = false)
    @Builder.Default
    private long tokenVersion = 0L;

    @JsonIgnore
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "user_roles",
        joinColumns = @JoinColumn(name = "user_id"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    @Builder.Default
    private Set<Role> roles = new HashSet<>();

    public UUID getTenantUuid() { return tenantFk; }

    public String getTenantName() { return tenant != null ? tenant.getName() : null; }

    public String getFullName() { return firstName + " " + lastName; }

    public UUID getUuid() { return getId(); }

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