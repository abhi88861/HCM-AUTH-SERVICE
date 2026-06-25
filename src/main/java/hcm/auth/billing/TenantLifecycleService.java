package hcm.auth.billing;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;

/**
 * Single funnel for tenant status mutations. Writes:
 *   - the new status on the tenant
 *   - a subscription_history row
 *   - an audit_logs row
 *
 * Other callers (SuperAdminController, the trial cron, Razorpay webhooks)
 * route through here so the side-effects can never drift.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TenantLifecycleService {

    private final TenantRepository              tenantRepository;
    private final UserRepository                userRepository;
    private final SubscriptionHistoryRepository historyRepository;
    private final AuditService                  auditService;

    @Transactional
    public Tenant changeStatus(Tenant tenant, Tenant.TenantStatus next, String notes, User actor) {
        Tenant.TenantStatus prev = tenant.getTenantStatus();
        if (prev == next) return tenant;

        tenant.setTenantStatus(next);
        tenantRepository.save(tenant);

        SubscriptionHistory.EventType evt = switch (next) {
            case ACTIVE       -> SubscriptionHistory.EventType.REACTIVATED;
            case SUSPENDED    -> SubscriptionHistory.EventType.SUSPENDED;
            case CANCELLED    -> SubscriptionHistory.EventType.CANCELLED;
            case PAST_DUE     -> SubscriptionHistory.EventType.PAYMENT_FAILED;
            case TRIAL        -> SubscriptionHistory.EventType.TRIAL_STARTED;
            default           -> SubscriptionHistory.EventType.PLAN_CHANGED;
        };
        historyRepository.save(SubscriptionHistory.builder()
                .tenant(tenant)
                .eventType(evt)
                .fromStatus(prev.name())
                .toStatus(next.name())
                .fromPlan(tenant.getPlan().name())
                .toPlan(tenant.getPlan().name())
                .notes(notes)
                .build());

        AuditAction auditAction = switch (next) {
            case SUSPENDED -> AuditAction.TENANT_SUSPENDED;
            case ACTIVE    -> AuditAction.TENANT_REACTIVATED;
            case CANCELLED -> AuditAction.TENANT_CANCELLED;
            default        -> AuditAction.TENANT_REACTIVATED;
        };
        auditService.log(auditAction, actor, "TENANT", tenant.getUuid().toString(),
                Map.of("from", prev.name(), "to", next.name(),
                        "tenantSlug", tenant.getSlug(),
                        "notes", notes != null ? notes : ""));

        log.info("Tenant {} status: {} → {}", tenant.getSlug(), prev, next);
        return tenant;
    }

    @Transactional
    public void recordPlanChange(Tenant tenant, Tenant.SubscriptionPlan toPlan, User actor) {
        Tenant.SubscriptionPlan from = tenant.getPlan();
        if (from == toPlan) return;
        tenant.setPlan(toPlan);
        tenantRepository.save(tenant);

        historyRepository.save(SubscriptionHistory.builder()
                .tenant(tenant)
                .eventType(SubscriptionHistory.EventType.PLAN_CHANGED)
                .fromPlan(from.name())
                .toPlan(toPlan.name())
                .fromStatus(tenant.getTenantStatus().name())
                .toStatus(tenant.getTenantStatus().name())
                .build());

        auditService.log(AuditAction.PLAN_CHANGED, actor, "TENANT", tenant.getUuid().toString(),
                Map.of("fromPlan", from.name(), "toPlan", toPlan.name()));
    }

    /** Best-effort resolution of the current user for audit attribution. */
    public Optional<User> resolveActor(String userUuid) {
        if (userUuid == null) return Optional.empty();
        try {
            return userRepository.findByUuid(java.util.UUID.fromString(userUuid));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
