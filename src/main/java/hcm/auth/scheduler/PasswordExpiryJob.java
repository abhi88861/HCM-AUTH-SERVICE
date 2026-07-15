package hcm.auth.scheduler;

import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.event.AuthNotificationPublisher;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Sends password-expiring reminders per the tenant's Company Settings
 * password_expiry_days policy (SRS §14).
 *
 * <p>Reminders fire at 7 / 3 / 1 days before expiry, and on the day of expiry.
 * At expiry, the user's next login lands on the password-reset flow — that
 * enforcement lives in {@code JwtAuthFilter} / login endpoints, not here.</p>
 *
 * <p><b>Fix vs previous:</b> both TODOs replaced with real
 * {@link AuthNotificationPublisher} calls that publish {@code SEND_EMAIL}
 * events to notification-service (SRS §25).</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PasswordExpiryJob {

    private static final int[] REMIND_AT_DAYS = { 7, 3, 1, 0 };

    private final UserRepository             userRepository;
    private final TenantRepository           tenantRepository;
    private final AuthNotificationPublisher  notifier;

    @Value("${platform.password-expiry-default-days:90}")
    private int defaultExpiryDays;

    /** Runs daily at 08:00. */
    @Scheduled(cron = "0 0 8 * * *")
    @Transactional(readOnly = true)
    public void run() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime windowEnd = now.plusDays(7);

        // Users whose password will expire in the next 7 days (across all tenants).
        // The per-user password_expires_at is set by the login flow using the
        // tenant's policy — we just read what's there.
        List<User> candidates = userRepository.findByPasswordExpiresAtBetween(now, windowEnd);

        int sent = 0;
        for (User user : candidates) {
            long daysUntilExpiry = ChronoUnit.DAYS.between(now.toLocalDate(),
                    user.getPasswordExpiresAt().toLocalDate());
            if (daysUntilExpiry < 0) continue;
            boolean shouldRemindToday = false;
            for (int day : REMIND_AT_DAYS) {
                if (day == daysUntilExpiry) { shouldRemindToday = true; break; }
            }
            if (!shouldRemindToday) continue;

            Tenant tenant = user.getTenantFk() == null ? null
                    : tenantRepository.findById(user.getTenantFk()).orElse(null);
            String tenantSchema = tenant != null ? tenant.getSchemaName() : "_platform";

            notifier.publishPasswordExpiringReminder(
                    tenantSchema,
                    user.getEmail(),
                    (user.getFirstName() == null ? "" : user.getFirstName()) + " "
                            + (user.getLastName() == null ? "" : user.getLastName()),
                    (int) daysUntilExpiry);
            sent++;
        }

        log.info("PasswordExpiryJob complete: {} candidates evaluated, {} reminders queued",
                candidates.size(), sent);
    }
}