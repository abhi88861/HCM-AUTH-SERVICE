package hcm.auth.notification;

import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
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
 * Idempotency-by-design: the outbox creates a fresh row per send, but because
 * we send only once per day-band and there are only 4 bands, duplicates are bounded.
 * A full idempotency table can be added later if marketing pressure requires it.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TrialExpiringReminderJob {

    private static final Set<Integer> REMIND_AT_DAYS = Set.of(7, 3, 1, 0);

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
        log.info("Trial-expiring reminder job running for {}", today);

        tenantRepository.findAll().stream()
                .filter(t -> t.getTenantStatus() == Tenant.TenantStatus.TRIAL)
                .filter(t -> t.getTrialEndsAt() != null)
                .forEach(t -> evaluateAndSend(t, today));
    }

    private void evaluateAndSend(Tenant tenant, LocalDate today) {
        LocalDate endsOn = tenant.getTrialEndsAt().toLocalDate();
        long daysRemaining = today.until(endsOn).getDays();
        if (daysRemaining < 0 || !REMIND_AT_DAYS.contains((int) daysRemaining)) return;

        User admin = userRepository.findOrgAdminForTenant(tenant.getId()).orElse(null);
        if (admin == null) {
            log.warn("Tenant {} has no ORG_ADMIN — skipping trial reminder", tenant.getSlug());
            return;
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
    }
}
