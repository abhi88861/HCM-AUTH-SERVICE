package hcm.auth.event;

import hcm.auth.entity.Tenant;
import hcm.auth.tenancy.AuthTenantProvisioner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Reacts to {@link TenantCreatedEvent} (Spring application event fired after
 * tenant creation commits).
 *
 * <p><b>Two responsibilities:</b></p>
 * <ol>
 *   <li>Ensure the per-tenant auth schema is provisioned (idempotent — repeat
 *       calls hit the {@link AuthTenantProvisioner} cache).</li>
 *   <li>Publish {@code TENANT_CREATED} on {@code tenant.lifecycle.v1} (SRS §31)
 *       so the 10 sibling services (employee, attendance, leave, payroll,
 *       recruitment, performance, dashboard, report, notification, billing)
 *       can provision their own per-tenant schemas via
 *       {@code AbstractTenantProvisioner}.</li>
 * </ol>
 *
 * <p>The Kafka publish is best-effort — if the broker is down we still complete
 * the local provisioning. Sibling services will re-provision on their next
 * request from the tenant (lazy provisioning fallback in
 * {@code AbstractTenantProvisioner}).</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class KafkaTenantEventPublisher {

    private static final int SCHEMA_VERSION = 1;
    private static final String PRODUCER    = "hcm-auth-service";

    private final AuthTenantProvisioner tenantProvisioner;
    private final ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider;

    @Async
    @EventListener
    public void on(TenantCreatedEvent event) {
        Tenant tenant = event.getTenant();
        String schemaName = tenant.getSchemaName();

        log.info("TenantCreated event: slug={}, subdomain={}, plan={}, admin={}",
                tenant.getSlug(), tenant.getSubdomain(),
                tenant.getPlan().name(), event.getAdminEmail());

        // ── 1. Provision the auth schema locally (idempotent) ─────────────────
        try {
            tenantProvisioner.ensureProvisioned(schemaName);
            log.info("Per-tenant Flyway migrations applied for schema={}", schemaName);
        } catch (Exception ex) {
            log.warn("Provisioner ensureProvisioned('{}') failed (likely already provisioned): {}",
                    schemaName, ex.getMessage());
        }

        // ── 2. Publish TENANT_CREATED to Kafka for the other 10 services ─────
        publishTenantCreated(tenant, event.getAdminEmail(), schemaName);
    }

    private void publishTenantCreated(Tenant tenant, String adminEmail, String schemaName) {
        KafkaTemplate<String, Object> kafkaTemplate = kafkaTemplateProvider.getIfAvailable();
        if (kafkaTemplate == null) {
            log.warn("KafkaTemplate not available — skipping TENANT_CREATED publish for {}. " +
                    "Sibling services will lazy-provision on first tenant request.", schemaName);
            return;
        }

        try {
            // Envelope shape matches KafkaEvent<T> so consumers in any service
            // deserialise it into their own hcm.{svc}.event.KafkaEvent record.
            KafkaEvent<Map<String, Object>> event = KafkaEvent.<Map<String, Object>>builder()
                    .eventId(UUID.randomUUID())
                    .eventType(EventType.TENANT_CREATED)
                    .schemaVersion(SCHEMA_VERSION)
                    .tenantId(schemaName)
                    .occurredAt(Instant.now())
                    .traceId(MDC.get("traceId"))
                    .producer(PRODUCER)
                    .payload(Map.of(
                            "tenantUuid",   tenant.getUuid().toString(),
                            "tenantSchema", schemaName,
                            "companyCode",  tenant.getSlug() == null ? "" : tenant.getSlug().toUpperCase(),
                            "companyName",  tenant.getName() == null ? "" : tenant.getName(),
                            "subdomain",    tenant.getSubdomain() == null ? "" : tenant.getSubdomain(),
                            "adminEmail",   adminEmail == null ? "" : adminEmail,
                            "plan",         tenant.getPlan() == null ? "TRIAL" : tenant.getPlan().name()
                    ))
                    .build();

            // Key on schemaName so all events for a tenant land on the same partition
            // (ordering guarantee within a tenant per SRS §31 envelope contract).
            kafkaTemplate.send(TopicCatalog.TENANT_LIFECYCLE, schemaName, event)
                    .whenComplete((ok, err) -> {
                        if (err != null) {
                            log.error("TENANT_CREATED publish failed for {}: {}",
                                    schemaName, err.getMessage(), err);
                        } else {
                            log.info("TENANT_CREATED published for {} (partition={}, offset={})",
                                    schemaName,
                                    ok.getRecordMetadata().partition(),
                                    ok.getRecordMetadata().offset());
                        }
                    });
        } catch (Exception ex) {
            // Never break the tenant registration flow on a publish failure.
            log.error("TENANT_CREATED synchronous publish threw for {}: {}",
                    schemaName, ex.getMessage(), ex);
        }
    }
}