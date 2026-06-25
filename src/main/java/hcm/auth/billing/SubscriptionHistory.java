package hcm.auth.billing;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.auth.entity.Tenant;
import hcm.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Append-only billing-state journal — one row per plan or status change on a
 * tenant. Powers the "billing history" view + the Razorpay reconciliation job.
 */
@Entity
@Table(name = "subscription_history")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class SubscriptionHistory extends BaseEntity {

    @Column(name = "tenant_fk", columnDefinition = "uuid", nullable = false)
    private UUID tenantFk;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_fk", insertable = false, updatable = false)
    private Tenant tenant;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 40)
    private EventType eventType;

    @Column(name = "from_plan", length = 30)   private String fromPlan;
    @Column(name = "to_plan",   length = 30)   private String toPlan;
    @Column(name = "from_status", length = 20) private String fromStatus;
    @Column(name = "to_status",   length = 20) private String toStatus;

    @Column(precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(length = 10)
    @Builder.Default
    private String currency = "INR";

    @Column(name = "razorpay_payment_id",      length = 100) private String razorpayPaymentId;
    @Column(name = "razorpay_subscription_id", length = 100) private String razorpaySubscriptionId;

    @Column(name = "effective_at", nullable = false)
    @Builder.Default
    private LocalDateTime effectiveAt = LocalDateTime.now();

    @Column(length = 500)
    private String notes;

    public enum EventType {
        TRIAL_STARTED,
        PLAN_CHANGED,
        TRIAL_ENDED,
        SUSPENDED,
        REACTIVATED,
        CANCELLED,
        PAYMENT_SUCCEEDED,
        PAYMENT_FAILED
    }
}
