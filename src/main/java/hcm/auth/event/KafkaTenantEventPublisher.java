package hcm.auth.event;

import hcm.auth.tenancy.AuthTenantProvisioner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Reacts to {@link TenantCreatedEvent} (Spring application event fired after
 * tenant creation commits).
 *
 * <p>Responsibilities:</p>
 * <ol>
 *   <li>Ensure the per-tenant schema is provisioned (Flyway migrations applied
 *       under {@code classpath:db/tenant-migration}). Idempotent — repeated calls
 *       for the same schema are no-ops thanks to {@link AuthTenantProvisioner}'s
 *       internal cache.</li>
 *   <li>Forward the event to Kafka topic {@code tenant.lifecycle.v1} with the
 *       standard envelope (per ADR-0003) so sibling services (employee,
 *       attendance, leave, payroll, performance, recruitment, notification)
 *       can provision their own per-tenant schemas.</li>
 * </ol>
 *
 * <p>Note: spring-kafka is not yet on the classpath in dev (Redis & Kafka are
 * commented out in pom.xml until Docker infra is ready). When Kafka comes back,
 * inject {@code EventPublisher} from hcm-common and call:</p>
 *
 * <pre>{@code
 *   events.publish(TopicCatalog.TENANT_LIFECYCLE, EventType.TENANT_CREATED,
 *                  tenant.getSchemaName(), payload);
 * }</pre>
 *
 * <p>Until then, this listener provisions the schema locally and logs the
 * event for downstream services to pick up via a separate sync path.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class KafkaTenantEventPublisher {

    private final AuthTenantProvisioner tenantProvisioner;

    @Async
    @EventListener
    public void on(TenantCreatedEvent event) {
        var tenant = event.getTenant();
        String schemaName = tenant.getSchemaName();

        log.info("TenantCreated event: slug={}, subdomain={}, plan={}, admin={}",
                tenant.getSlug(), tenant.getSubdomain(),
                tenant.getPlan().name(), event.getAdminEmail());

        try {
            tenantProvisioner.ensureProvisioned(schemaName);
            log.info("Per-tenant Flyway migrations applied for schema={}", schemaName);
        } catch (Exception e) {
            // TenantSchemaService.createTenantSchema was probably called during
            // registration already; this is the post-commit safety net.
            log.warn("Provisioner ensureProvisioned('{}') failed (likely already provisioned): {}",
                    schemaName, e.getMessage());
        }

        // TODO(kafka): publish TENANT_CREATED on tenant.lifecycle.v1 with hcm.common.event.KafkaEvent envelope
        // once spring-kafka is restored to the classpath. Payload: TenantCreatedPayload.
    }
}
