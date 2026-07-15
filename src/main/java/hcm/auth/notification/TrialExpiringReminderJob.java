package hcm.auth.notification;

import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

/**
 * Sends "trial ending soon" reminders to each tenant's ORG_ADMIN.
 * Triggers on the 7th, 3rd, and 1st day before trial expiry, plus the day of.
 *
 * <p>Idempotency-by-design: only 4 send bands per tenant per trial, and the job
 * runs once daily — worst case each tenant gets 4 reminders total. A full
 * idempotency table can be added later if marketing pressure requires it.</p>
 *
 * <p>Fixed: previously scanned every tenant with {@code tenantRepository.findAll()}
 * then filtered in memory. Now paged and DB-filtered to the 8-day window
 * (max daysRemaining is 7).</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TrialExpiringReminderJob {

    private static final Set<Integer> REMIND_AT_DAYS = Set.of(7, 3, 1, 0);
    private static final int          PAGE_SIZE      = 200;

    private final TenantRepository    tenantRepository;
    private final UserRepository      userRepository;
    private final NotificationService notificationService;

    @Value("${platform.product-name:HCM Platform}")
    private String platformName;

    /** Every day at 09:00 server time. */
    @Scheduled(cron = "0 0 9 * * *")
    @Transactional(readOnly = true)
    public void run() {
        LocalDate today = LocalDate.now();
        // Trials that end anywhere in [today, today+7] are candidates.
        // Anything outside that window cannot match REMIND_AT_DAYS anyway.
        LocalDateTime windowStart = today.atStartOfDay();
        LocalDateTime windowEnd   = today.plusDays(7).atTime(23, 59, 59);

        log.info("Trial-expiring reminder job running for {} (window {} → {})",
                today, windowStart, windowEnd);

        int page = 0;
        int totalSent = 0;
        Page<Tenant> slice;
        do {
            slice = tenantRepository.findTrialsEndingBetween(
                    windowStart, windowEnd, PageRequest.of(page++, PAGE_SIZE));
            for (Tenant t : slice) {
                if (evaluateAndSend(t, today)) totalSent++;
            }
        } while (slice.hasNext());

        log.info("Trial-expiring reminder job finished: {} tenants examined, {} reminders queued",
                slice.getTotalElements(), totalSent);
    }

    /**
     * @return true if a reminder was actually queued for this tenant.
     */
    private boolean evaluateAndSend(Tenant tenant, LocalDate today) {
        LocalDate endsOn = tenant.getTrialEndsAt().toLocalDate();
        long daysRemaining = today.until(endsOn).getDays();
        if (daysRemaining < 0 || !REMIND_AT_DAYS.contains((int) daysRemaining)) return false;

        User admin = userRepository.findOrgAdminForTenant(tenant.getId()).orElse(null);
        if (admin == null) {
            log.warn("Tenant {} has no ORG_ADMIN — skipping trial reminder", tenant.getSlug());
            return false;
        }

        notificationService.enqueue(EmailRequest.builder()
                .template(EmailTemplate.TRIAL_EXPIRING)
                .to(admin.getEmail())
                .tenant(tenant)
                .variables(Map.of(
                        "adminFirstName",  admin.getFirstName(),
                        "orgName",         tenant.getName(),
                        "trialEndsAt",     tenant.getTrialEndsAt(),
                        "daysRemaining",   (int) daysRemaining,
                        "platformName",    platformName
                ))
                .build());

        log.info("Trial reminder queued for {} (ends in {} days)",
                tenant.getSlug(), daysRemaining);
        return true;
    }
}