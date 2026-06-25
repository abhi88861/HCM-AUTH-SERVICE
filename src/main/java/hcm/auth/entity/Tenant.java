package hcm.auth.entity;

import hcm.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Platform-side tenant master row (one per organisation). Lives in the {@code hcm}
 * schema. Subscribers and per-tenant data live in {@code company_{code}} schemas.
 *
 * <p>Extends {@link BaseEntity} so it picks up the canonical UUID v7 PK, audit
 * columns, soft-delete and optimistic locking. The {@code tenantId} column on
 * BaseEntity is left null on this row — a tenant is not "inside" another tenant.</p>
 */
@Entity
@Table(name = "tenants")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class Tenant extends BaseEntity {

    @Column(nullable = false, length = 200)
    private String name;

    @Column(unique = true, nullable = false, length = 100)
    private String slug;

    /**
     * URL-safe subdomain — chosen at registration, used as
     *   https://{subdomain}.hcmplatform.com
     * Lowercase letters/digits/hyphens only.
     */
    @Column(length = 63, unique = true)
    private String subdomain;

    /**
     * Dedicated Postgres schema name for this tenant's data.
     * Format: "tenant_{slug-with-underscores}_{6-char-suffix}"
     */
    @Column(name = "schema_name", unique = true, nullable = false, length = 100)
    private String schemaName;

    @Column(unique = true, nullable = false, length = 255)
    private String email;

    @Column(length = 20)
    private String phone;

    @Column(name = "logo_url")
    private String logoUrl;

    @Column(name = "primary_color", length = 7)
    private String primaryColor;

    @Column(name = "support_email", length = 255)
    private String supportEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "tenant_status", nullable = false, length = 20)
    @Builder.Default
    private TenantStatus tenantStatus = TenantStatus.TRIAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan", nullable = false, length = 30)
    @Builder.Default
    private SubscriptionPlan plan = SubscriptionPlan.TRIAL;

    @Column(name = "trial_ends_at")
    private LocalDateTime trialEndsAt;

    @Column(name = "paid_until")
    private LocalDateTime paidUntil;

    /**
     * Cached employee count, kept in sync by employee-service via internal callback.
     * Used to enforce TRIAL plan's 15-employee cap.
     */
    @Column(name = "employee_count", nullable = false)
    @Builder.Default
    private Integer employeeCount = 0;

    @Column(name = "max_employees")
    @Builder.Default
    private Integer maxEmployees = 15;

    // ── Billing (Razorpay) ───────────────────────────────────
    @Column(name = "razorpay_customer_id", length = 100)
    private String razorpayCustomerId;

    @Column(name = "razorpay_subscription_id", length = 100)
    private String razorpaySubscriptionId;

    @Column(name = "payment_method_id", length = 100)
    private String paymentMethodId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method_status", nullable = false, length = 30)
    @Builder.Default
    private PaymentMethodStatus paymentMethodStatus = PaymentMethodStatus.PENDING;

    // ── Profile ──────────────────────────────────────────────
    @Column(length = 100)
    private String industry;

    @Column(length = 50)
    @Builder.Default
    private String country = "IN";

    @Column(length = 50)
    @Builder.Default
    private String timezone = "Asia/Kolkata";

    /**
     * Returns the UUID PK from {@link BaseEntity}. Kept for legacy code that
     * referred to {@code getUuid()} pre-migration; new code should call
     * {@link #getId()} directly.
     */
    public java.util.UUID getUuid() {
        return getId();
    }

    public enum TenantStatus {
        PENDING_VERIFICATION,  // signed up, waiting for OTP verify
        TRIAL,                 // verified, 30-day free
        ACTIVE,                // paid annual plan
        PAST_DUE,              // payment failed, grace period
        SUSPENDED,             // payment failed past grace, no login
        CANCELLED              // tenant cancelled, schema retained for 90 days
    }

    public enum SubscriptionPlan {
        TRIAL, BASIC, PROFESSIONAL, ENTERPRISE
    }

    public enum PaymentMethodStatus {
        PENDING,        // captured at signup, awaiting first verification
        ACTIVE,         // mandate active, can be auto-charged
        FAILED,         // last charge failed
        REVOKED         // tenant removed it
    }
}
