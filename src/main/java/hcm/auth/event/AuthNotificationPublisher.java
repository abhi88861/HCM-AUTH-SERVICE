package hcm.auth.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Publishes {@code SEND_EMAIL} messages on the {@code notification.outbound.v1}
 * topic. Notification-service consumes these and dispatches via the tenant's
 * SMTP config (SRS §25).
 *
 * <p>Auth-service uses this for:</p>
 * <ul>
 *   <li>Welcome emails on user provisioning (SRS §16 — bulk import path)</li>
 *   <li>Password-expiring reminders (SRS §14 password policy)</li>
 *   <li>Password-reset link emails</li>
 * </ul>
 *
 * <p>The payload shape mirrors {@code SendEmailPayload} used across the platform
 * (SRS §25 placeholders). Every publish is best-effort — a Kafka outage doesn't
 * fail the caller.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuthNotificationPublisher {

    private static final String PRODUCER = "auth-service";
    private static final int    SCHEMA_VERSION = 1;

    private final ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider;

    /**
     * Welcome email after a user is provisioned. Contains the temporary
     * password + login URL. The template is resolved on the notification-service
     * side.
     */
    public void publishWelcomeEmail(String tenantSchema,
                                    String toEmail,
                                    String employeeName,
                                    String companyName,
                                    String companyCode,
                                    String temporaryPassword,
                                    String loginUrl) {
        publish("WELCOME_EMPLOYEE", tenantSchema, Map.of(
                "template", "WELCOME_EMPLOYEE",
                "to",       toEmail,
                "variables", Map.of(
                        "employeeName",     nz(employeeName),
                        "companyName",      nz(companyName),
                        "companyCode",      nz(companyCode),
                        "username",         nz(toEmail),
                        "tempPassword",     nz(temporaryPassword),
                        "loginUrl",         nz(loginUrl))));
    }

    /** Password-expiring-soon reminder. */
    public void publishPasswordExpiringReminder(String tenantSchema,
                                                String toEmail,
                                                String userName,
                                                int daysUntilExpiry) {
        publish("PASSWORD_EXPIRING", tenantSchema, Map.of(
                "template", "PASSWORD_EXPIRING",
                "to",       toEmail,
                "variables", Map.of(
                        "userName",       nz(userName),
                        "daysUntilExpiry", daysUntilExpiry)));
    }

    /** Password-reset link email. */
    public void publishPasswordResetLink(String tenantSchema,
                                         String toEmail,
                                         String userName,
                                         String resetLink) {
        publish("PASSWORD_RESET_LINK", tenantSchema, Map.of(
                "template", "PASSWORD_RESET_LINK",
                "to",       toEmail,
                "variables", Map.of(
                        "userName",  nz(userName),
                        "resetLink", nz(resetLink))));
    }

    // ─────────────────────── internal ───────────────────────

    private void publish(String templateCode, String tenantSchema, Map<String, Object> payload) {
        KafkaTemplate<String, Object> kafka = kafkaTemplateProvider.getIfAvailable();
        if (kafka == null) {
            log.warn("KafkaTemplate not available — skipping notification {} on {}",
                    templateCode, tenantSchema);
            return;
        }
        try {
            KafkaEvent<Map<String, Object>> event = KafkaEvent.<Map<String, Object>>builder()
                    .eventId(UUID.randomUUID())
                    .eventType("SEND_EMAIL")
                    .schemaVersion(SCHEMA_VERSION)
                    .tenantId(tenantSchema)
                    .occurredAt(Instant.now())
                    .traceId(MDC.get("traceId"))
                    .producer(PRODUCER)
                    .payload(payload)
                    .build();
            kafka.send(TopicCatalog.NOTIFICATION_OUTBOUND, tenantSchema, event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Async notification publish failed: template={} tenant={} to={} err={}",
                                    templateCode, tenantSchema, payload.get("to"), ex.getMessage(), ex);
                        } else {
                            log.debug("Notification published: {} for tenant {} to {}",
                                    templateCode, tenantSchema, payload.get("to"));
                        }
                    });
        } catch (Exception ex) {
            log.error("Sync publish failure for notification {}: {}", templateCode, ex.getMessage(), ex);
        }
    }

    private static String nz(String s) { return s == null ? "" : s; }
}