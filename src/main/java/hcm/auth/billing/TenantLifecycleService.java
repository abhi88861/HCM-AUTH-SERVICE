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
 * Tenant status/plan mutations from the auth side.
 *
 * <p>Auth writes the tenant row + an audit log; the subscription lifecycle
 * journal is owned by billing-service (PlanChangeHistory) — auth publishes
 * status transitions on Kafka and billing consumes them there.</p>
 *
 * <p>Callers (SuperAdminController, TENANT_STATUS_CHANGED consumer) go
 * through here so audit trail and side effects stay consistent.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TenantLifecycleService {

    private final TenantRepository tenantRepository;
    private final UserRepository   userRepository;
    private final AuditService     auditService;

    @Transactional
    public Tenant changeStatus(Tenant tenant, Tenant.TenantStatus next, String notes, User actor) {
        Tenant.TenantStatus prev = tenant.getTenantStatus();
        if (prev == next) return tenant;

        tenant.setTenantStatus(next);
        tenantRepository.save(tenant);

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
