package hcm.auth.billing;

import hcm.auth.entity.Tenant;
import hcm.auth.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Daily job: drives the trial → past-due → suspended state machine.
 *
 *   trial_ends_at < now  AND no paid plan picked   → PAST_DUE
 *   PAST_DUE for > grace days                       → SUSPENDED
 *
 * "Paid plan picked" is detected via tenant.plan != TRIAL — the registration
 * flow leaves the plan as TRIAL until a paid subscription is started.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TrialExpirationJob {

    private final TenantRepository       tenantRepository;
    private final TenantLifecycleService lifecycleService;

    @Value("${trial.grace-days:7}")
    private int graceDays;

    /** 02:00 UTC every day. */
    @Scheduled(cron = "0 0 2 * * *")
    @Transactional
    public void run() {
        LocalDateTime now = LocalDateTime.now();
        List<Tenant> allTenants = tenantRepository.findAll();

        int expiredToPastDue = 0;
        int pastDueToSuspended = 0;

        for (Tenant t : allTenants) {
            if (t.getTenantStatus() == Tenant.TenantStatus.TRIAL
                    && t.getTrialEndsAt() != null
                    && t.getTrialEndsAt().isBefore(now)
                    && t.getPlan() == Tenant.SubscriptionPlan.TRIAL) {

                lifecycleService.changeStatus(t, Tenant.TenantStatus.PAST_DUE,
                        "Trial expired, no paid plan selected", null);
                expiredToPastDue++;
            } else if (t.getTenantStatus() == Tenant.TenantStatus.PAST_DUE
                    && t.getTrialEndsAt() != null
                    && t.getTrialEndsAt().plusDays(graceDays).isBefore(now)) {

                lifecycleService.changeStatus(t, Tenant.TenantStatus.SUSPENDED,
                        "Suspended after " + graceDays + "-day grace period", null);
                pastDueToSuspended++;
            }
        }
        log.info("Trial expiry sweep: {} → PAST_DUE, {} → SUSPENDED",
                expiredToPastDue, pastDueToSuspended);
    }
}
