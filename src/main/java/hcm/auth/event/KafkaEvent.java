package hcm.auth.event;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

/**
 * Standard envelope wrapping every Kafka event the platform emits.
 * Per ADR-0003. Copied out of the former {@code hcm-common} shared library so
 * this service is self-contained.
 *
 * <p>JSON shape on the wire:</p>
 * <pre>{@code
 * {
 *   "eventId":       "01933a4c-2f80-7c92-9c4a-92e9c5b1f000",
 *   "eventType":     "TENANT_CREATED",
 *   "schemaVersion": 1,
 *   "tenantId":      "company_acme",
 *   "occurredAt":    "2026-06-22T10:14:33.219Z",
 *   "traceId":       "0af7651916cd43dd8448eb211c80319c",
 *   "producer":      "billing",
 *   "payload":       { ... }
 * }
 * }</pre>
 *
 * <p>Wire compatibility is preserved across services because Jackson
 * deserialisation binds by field name, not by fully-qualified class name.
 * A {@code hcm.billing.event.KafkaEvent} produced by billing-service is
 * safely consumed as {@code hcm.auth.event.KafkaEvent} here.</p>
 */
@Builder
public record KafkaEvent<T>(
        UUID eventId,
        String eventType,
        int schemaVersion,
        String tenantId,
        Instant occurredAt,
        String traceId,
        String producer,
        T payload
) {}
