package hcm.auth.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import hcm.auth.tenancy.AuthTenantProvisioner;
import hcm.common.event.EventType;
import hcm.common.event.TopicCatalog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Consumes {@code tenant.lifecycle.v1} from Kafka. On {@code TENANT_CREATED}
 * eagerly ensures the per-tenant auth schema exists so the first user login
 * for that tenant doesn't pay the Flyway migration cost.
 *
 * <p>Complements — does not replace — the in-process Spring event that fires
 * from the Auth-owned tenant registration flow. Both paths are idempotent
 * thanks to {@link AuthTenantProvisioner}'s internal cache.</p>
 *
 * <p>Opt-out via {@code hcm.kafka.listeners.enabled=false} for local dev
 * without a broker.</p>
 */
@Component
@ConditionalOnClass(KafkaTemplate.class)
@ConditionalOnProperty(value = "hcm.kafka.listeners.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class TenantLifecycleListener {

    private final ObjectMapper objectMapper;
    private final ObjectProvider<AuthTenantProvisioner> provisionerProvider;

    @KafkaListener(
            topics = TopicCatalog.TENANT_LIFECYCLE,
            groupId = "${spring.application.name}-tenant",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onEvent(@Payload Object envelope,
                        @Header(value = TopicCatalog.HEADER_EVENT_TYPE, required = false) String headerEventType) {
        try {
            JsonNode node = objectMapper.valueToTree(envelope);
            String type = headerEventType != null ? headerEventType : text(node, "eventType");
            String tenantSchema = text(node, "tenantId");
            if (type == null || tenantSchema == null) return;
            if (!EventType.TENANT_CREATED.equals(type)) return;

            AuthTenantProvisioner provisioner = provisionerProvider.getIfAvailable();
            if (provisioner != null) {
                provisioner.ensureProvisioned(tenantSchema);
                log.info("Auth schema for tenant '{}' eagerly provisioned via TENANT_CREATED.", tenantSchema);
            }
        } catch (Exception ex) {
            log.error("Failed to process tenant.lifecycle event: {}", ex.getMessage(), ex);
        }
    }

    private static String text(JsonNode node, String field) {
        if (node == null) return null;
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? null : v.asText();
    }
}
