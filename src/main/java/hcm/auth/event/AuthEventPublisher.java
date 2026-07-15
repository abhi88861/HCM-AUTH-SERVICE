package hcm.auth.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Publishes all Auth Service outbound Kafka events onto the {@code auth-events}
 * topic. Spec §A.20 — USER_CREATED, USER_UPDATED, USER_DEACTIVATED, ROLE_CREATED,
 * ROLE_UPDATED, PERMISSION_CREATED, PERMISSION_UPDATED.
 *
 * <p>Every event is wrapped in the shared {@link KafkaEvent} envelope so
 * downstream consumers (billing, notification, employee) can rely on a stable
 * shape. Permissions are platform-scope; a synthetic tenantId of {@value #PLATFORM_TENANT}
 * is stamped so the envelope's tenantId is never null.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuthEventPublisher {

    private static final String TOPIC            = TopicCatalog.AUTH_EVENTS;
    private static final String PRODUCER         = "auth-service";
    private static final int    SCHEMA_VERSION   = 1;
    /** Sentinel used on platform-scope events (permission catalog changes). */
    private static final String PLATFORM_TENANT  = "_platform";

    private final KafkaTemplate<String, KafkaEvent<?>> kafkaTemplate;

    // ─────────────────────────── User events ───────────────────────────

    public void publishUserCreated(UUID userId, String tenantId, String email) {
        publish("USER_CREATED", tenantId, Map.of(
                "userId",   userId.toString(),
                "tenantId", tenantId,
                "email",    email));
    }

    public void publishUserUpdated(UUID userId, String tenantId, String email) {
        publish("USER_UPDATED", tenantId, Map.of(
                "userId",   userId.toString(),
                "tenantId", tenantId,
                "email",    email));
    }

    public void publishUserDeactivated(UUID userId, String tenantId, String email) {
        publish("USER_DEACTIVATED", tenantId, Map.of(
                "userId",   userId.toString(),
                "tenantId", tenantId,
                "email",    email));
    }

    // ─────────────────────────── Role events ───────────────────────────

    public void publishRoleCreated(UUID roleId, String tenantId, String roleCode) {
        publish("ROLE_CREATED", tenantId, Map.of(
                "roleId",   roleId.toString(),
                "tenantId", tenantId,
                "roleCode", roleCode));
    }

    public void publishRoleUpdated(UUID roleId, String tenantId, String roleCode) {
        publish("ROLE_UPDATED", tenantId, Map.of(
                "roleId",   roleId.toString(),
                "tenantId", tenantId,
                "roleCode", roleCode));
    }

    // ─────────────────────── Permission events (platform-scope) ───────────────────────

    public void publishPermissionCreated(UUID permissionId, String moduleCode, String actionCode) {
        publish("PERMISSION_CREATED", PLATFORM_TENANT, Map.of(
                "permissionId", permissionId.toString(),
                "moduleCode",   moduleCode,
                "actionCode",   actionCode));
    }

    public void publishPermissionUpdated(UUID permissionId, String moduleCode, String actionCode) {
        publish("PERMISSION_UPDATED", PLATFORM_TENANT, Map.of(
                "permissionId", permissionId.toString(),
                "moduleCode",   moduleCode,
                "actionCode",   actionCode));
    }

    // ─────────────────────────── Internal ───────────────────────────

    private void publish(String eventType, String tenantId, Map<String, String> payload) {
        try {
            KafkaEvent<Map<String, String>> event = KafkaEvent.<Map<String, String>>builder()
                    .eventId(UUID.randomUUID())
                    .eventType(eventType)
                    .schemaVersion(SCHEMA_VERSION)
                    .tenantId(tenantId)
                    .occurredAt(Instant.now())
                    .traceId(MDC.get("traceId"))
                    .producer(PRODUCER)
                    .payload(payload)
                    .build();

            kafkaTemplate.send(TOPIC, eventType, event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            // Kafka failure must not abort the auth transaction. An outbox pattern
                            // is the proper long-term fix (see AUTH-OUTBOX in handoff doc).
                            log.error("Async publish failed for {} event tenant {}: {}",
                                    eventType, tenantId, ex.getMessage(), ex);
                        } else {
                            log.debug("Published {} event for tenant {}: {}",
                                    eventType, tenantId, payload);
                        }
                    });
        } catch (Exception e) {
            // Synchronous failure — serializer error, producer buffer full with
            // block.on.buffer.full=false, or no broker configured. Auth transaction
            // continues; caller sees a completed operation.
            log.error("Sync publish failed for {} event tenant {}: {}",
                    eventType, tenantId, e.getMessage(), e);
        }
    }
}