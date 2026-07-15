package hcm.auth.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import hcm.auth.cache.TenantCacheInvalidator;
import hcm.auth.entity.User;
import hcm.auth.event.payload.EmployeeCreatedPayload;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.security.TenantSessionRevoker;
import hcm.auth.service.EmployeeUserProvisioner;
import hcm.auth.serviceImpl.TenantAuthServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Kafka consumers for auth-service. Consumes:
 * <ul>
 *   <li><b>tenant.lifecycle.v1</b> — TENANT_CREATED (creates local tenant + admin
 *       user via {@link TenantAuthServiceImpl#completeTenantRegistrationFromEvent}).</li>
 *   <li><b>billing.lifecycle.v1</b> — TENANT_SUSPENDED / SUBSCRIPTION_UPGRADED /
 *       SUBSCRIPTION_EXPIRED (Redis cache updates + session revocation).</li>
 *   <li><b>employee.lifecycle.v1</b> — EMPLOYEE_CREATED / TERMINATED / REHIRED.</li>
 *   <li><b>recruitment.lifecycle.v1</b> — CANDIDATE_HIRED (informational).</li>
 *   <li><b>import.lifecycle.v1</b> — IMPORT_JOB_COMPLETED (informational).</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuthKafkaConsumers {

    private final ObjectMapper            objectMapper;
    private final EmployeeUserProvisioner employeeUserProvisioner;
    private final TenantCacheInvalidator  cacheInvalidator;
    private final TenantSessionRevoker    sessionRevoker;
    private final UserRepository          userRepository;
    private final TenantRepository        tenantRepository;
    private final TenantAuthServiceImpl   tenantAuthService;
    private final hcm.auth.security.TokenVersionStore tokenVersionStore;

    // ═══════════════════════════════════════════════════════════════════════
    // Tenant lifecycle — TENANT_CREATED lands us in the async provisioning path
    // (billing owns the Razorpay + payment side; we own the auth schema + admin
    // user).
    // ═══════════════════════════════════════════════════════════════════════
    @KafkaListener(topics = TopicCatalog.TENANT_LIFECYCLE,
                   groupId = "${spring.application.name}-tenant-lifecycle",
                   containerFactory = "kafkaListenerContainerFactory")
    public void onTenantEvent(@Payload Object envelope,
                              @Header(value = TopicCatalog.HEADER_EVENT_TYPE, required = false) String eventType) {
        try {
            JsonNode node = objectMapper.valueToTree(envelope);
            String type = eventType != null ? eventType : text(node, "eventType");
            if (type == null) return;

            switch (type) {
                case EventType.TENANT_CREATED     -> handleTenantCreated(node);
                case EventType.TENANT_REACTIVATED -> handleTenantReactivated(node);
                default -> log.debug("Ignoring tenant event: {}", type);
            }
        } catch (Exception e) {
            log.error("Error processing tenant event: {}", e.getMessage(), e);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Billing events
    // ═══════════════════════════════════════════════════════════════════════
    @KafkaListener(topics = TopicCatalog.BILLING_LIFECYCLE,
                   groupId = "${spring.application.name}-billing-events",
                   containerFactory = "kafkaListenerContainerFactory")
    public void onBillingEvent(@Payload Object envelope,
                               @Header(value = TopicCatalog.HEADER_EVENT_TYPE, required = false) String eventType) {
        try {
            JsonNode node = objectMapper.valueToTree(envelope);
            String type = eventType != null ? eventType : text(node, "eventType");
            if (type == null) return;

            switch (type) {
                case "TENANT_SUSPENDED"      -> handleTenantSuspended(node);
                case "SUBSCRIPTION_UPGRADED" -> handleSubscriptionUpgraded(node);
                case "SUBSCRIPTION_EXPIRED"  -> handleSubscriptionExpired(node);
                default -> log.debug("Ignoring billing event: {}", type);
            }
        } catch (Exception e) {
            log.error("Error processing billing event: {}", e.getMessage(), e);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Employee lifecycle
    // ═══════════════════════════════════════════════════════════════════════
    @KafkaListener(topics = TopicCatalog.EMPLOYEE_LIFECYCLE,
                   groupId = "${spring.application.name}-employee-lifecycle",
                   containerFactory = "kafkaListenerContainerFactory")
    public void onEmployeeEvent(@Payload Object envelope,
                                @Header(value = TopicCatalog.HEADER_EVENT_TYPE, required = false) String eventType) {
        try {
            JsonNode node = objectMapper.valueToTree(envelope);
            String type = eventType != null ? eventType : text(node, "eventType");
            if (type == null) return;

            switch (type) {
                case EventType.EMPLOYEE_CREATED    -> handleEmployeeCreated(node);
                case EventType.EMPLOYEE_TERMINATED -> handleEmployeeTerminated(node);
                case EventType.EMPLOYEE_REHIRED    -> handleEmployeeRehired(node);
                default -> log.debug("Ignoring employee event: {}", type);
            }
        } catch (Exception e) {
            log.error("Error processing employee event: {}", e.getMessage(), e);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Recruitment + Import — informational logs (kept from previous version)
    // ═══════════════════════════════════════════════════════════════════════
    @KafkaListener(topics = TopicCatalog.RECRUITMENT_LIFECYCLE,
                   groupId = "${spring.application.name}-recruitment-lifecycle",
                   containerFactory = "kafkaListenerContainerFactory")
    public void onRecruitmentEvent(@Payload Object envelope,
                                   @Header(value = TopicCatalog.HEADER_EVENT_TYPE, required = false) String eventType) {
        try {
            JsonNode node = objectMapper.valueToTree(envelope);
            String type = eventType != null ? eventType : text(node, "eventType");
            if (EventType.CANDIDATE_HIRED.equals(type)) {
                log.info("CANDIDATE_HIRED received (tenant={}, email={}). User provisioned via subsequent EMPLOYEE_CREATED.",
                        text(node, "tenantId"), text(node.get("payload"), "email"));
            }
        } catch (Exception e) {
            log.error("Error processing recruitment event: {}", e.getMessage(), e);
        }
    }

    @KafkaListener(topics = TopicCatalog.IMPORT_LIFECYCLE,
                   groupId = "${spring.application.name}-import-lifecycle",
                   containerFactory = "kafkaListenerContainerFactory")
    public void onImportEvent(@Payload Object envelope,
                              @Header(value = TopicCatalog.HEADER_EVENT_TYPE, required = false) String eventType) {
        try {
            JsonNode node = objectMapper.valueToTree(envelope);
            String type = eventType != null ? eventType : text(node, "eventType");
            if (EventType.IMPORT_JOB_COMPLETED.equals(type)) {
                log.info("IMPORT_JOB_COMPLETED received (tenant={}, importJobId={}).",
                        text(node, "tenantId"), text(node.get("payload"), "importJobId"));
            }
        } catch (Exception e) {
            log.error("Error processing import event: {}", e.getMessage(), e);
        }
    }

    // ── Kafka event handlers ─────────────────────────────────────────────

    /** TENANT_CREATED (from billing) → provision auth schema + create admin user. */
    private void handleTenantCreated(JsonNode node) {
        String tenantSchema = text(node, "tenantId");
        JsonNode payload    = node.get("payload");
        if (payload == null || payload.isNull()) {
            log.warn("TENANT_CREATED missing payload — dropping (tenant={})", tenantSchema);
            return;
        }
        try {
            UUID   tenantUuid  = UUID.fromString(text(payload, "tenantUuid"));
            String slug        = text(payload, "companyCode");
            String companyName = text(payload, "companyName");
            String adminEmail  = text(payload, "adminEmail");
            String plan        = text(payload, "plan");

            tenantAuthService.completeTenantRegistrationFromEvent(
                    tenantUuid, tenantSchema, slug != null ? slug.toLowerCase() : slug,
                    companyName, adminEmail, plan);
        } catch (Exception ex) {
            log.error("Failed to complete tenant registration for {}: {}",
                    tenantSchema, ex.getMessage(), ex);
        }
    }

    private void handleTenantReactivated(JsonNode node) {
        String tenantSchema = text(node, "tenantId");
        log.info("TENANT_REACTIVATED for tenant: {}", tenantSchema);
        cacheInvalidator.setSubscriptionStatus(tenantSchema, "ACTIVE");
        cacheInvalidator.invalidateFeaturesAndPermissions(tenantSchema);
    }

    /** TENANT_SUSPENDED — write cache + revoke every session in the tenant. */
    @Transactional
    private void handleTenantSuspended(JsonNode node) {
        String tenantSchema = text(node, "tenantId");
        log.info("Processing TENANT_SUSPENDED for tenant: {}", tenantSchema);

        cacheInvalidator.setSubscriptionStatus(tenantSchema, "SUSPENDED");

        tenantRepository.findBySchemaName(tenantSchema).ifPresentOrElse(
                t -> {
                    int revoked = sessionRevoker.revokeAllForTenant(t.getId());
                    log.info("TENANT_SUSPENDED: revoked {} sessions in tenant {}", revoked, tenantSchema);
                },
                () -> log.warn("TENANT_SUSPENDED: tenant {} not found in auth — cache updated but sessions not revoked",
                        tenantSchema));
    }

    /** SUBSCRIPTION_UPGRADED — flush feature/permission caches; sessions stay valid. */
    private void handleSubscriptionUpgraded(JsonNode node) {
        String tenantSchema = text(node, "tenantId");
        log.info("Processing SUBSCRIPTION_UPGRADED for tenant: {}", tenantSchema);
        cacheInvalidator.invalidateFeaturesAndPermissions(tenantSchema);
    }

    /** SUBSCRIPTION_EXPIRED — cache to EXPIRED + revoke all sessions. */
    @Transactional
    private void handleSubscriptionExpired(JsonNode node) {
        String tenantSchema = text(node, "tenantId");
        log.info("Processing SUBSCRIPTION_EXPIRED for tenant: {}", tenantSchema);

        cacheInvalidator.setSubscriptionStatus(tenantSchema, "EXPIRED");

        tenantRepository.findBySchemaName(tenantSchema).ifPresentOrElse(
                t -> sessionRevoker.revokeAllForTenant(t.getId()),
                () -> log.warn("SUBSCRIPTION_EXPIRED: tenant {} not found in auth", tenantSchema));
    }

    private void handleEmployeeCreated(JsonNode node) {
        String tenantSchema = text(node, "tenantId");
        JsonNode payloadNode = node.get("payload");
        if (payloadNode == null || payloadNode.isNull()) {
            log.warn("EMPLOYEE_CREATED missing payload — dropping (tenant={})", tenantSchema);
            return;
        }
        try {
            EmployeeCreatedPayload payload =
                    objectMapper.treeToValue(payloadNode, EmployeeCreatedPayload.class);
            employeeUserProvisioner.provisionFromEvent(tenantSchema, payload)
                    .ifPresentOrElse(
                            uuid -> log.debug("EMPLOYEE_CREATED handled — userUuid={}", uuid),
                            () -> log.warn("EMPLOYEE_CREATED handling produced no userUuid (tenant={}, email={})",
                                    tenantSchema, payload.workEmail()));
        } catch (Exception e) {
            log.error("Failed to deserialise EMPLOYEE_CREATED payload: {}", e.getMessage(), e);
        }
    }

    /** EMPLOYEE_TERMINATED — flip user to INACTIVE, revoke their sessions. */
    @Transactional
    private void handleEmployeeTerminated(JsonNode node) {
        String tenantSchema = text(node, "tenantId");
        String employeeUuidStr = text(node.get("payload"), "employeeUuid");
        log.info("Processing EMPLOYEE_TERMINATED for tenant: {}, employee: {}",
                tenantSchema, employeeUuidStr);

        if (employeeUuidStr == null) return;

        tenantRepository.findBySchemaName(tenantSchema).ifPresentOrElse(t -> {
            UUID employeeUuid = UUID.fromString(employeeUuidStr);
            userRepository.findByEmployeeAndTenant(employeeUuid, t.getId()).ifPresentOrElse(
                    user -> {
                        long newVersion = user.getTokenVersion() + 1;
                        user.setUserStatus(User.UserStatus.INACTIVE);
                        user.setTokenVersion(newVersion);
                        userRepository.save(user);
                        tokenVersionStore.publish(user.getUuid(), newVersion);
                        log.info("User {} deactivated + sessions revoked (employee terminated)",
                                user.getEmail());
                    },
                    () -> log.warn("EMPLOYEE_TERMINATED: no user found for employee {} in tenant {}",
                            employeeUuid, tenantSchema));
        }, () -> log.warn("EMPLOYEE_TERMINATED: tenant {} not resolvable", tenantSchema));
    }

    /** EMPLOYEE_REHIRED — flip to ACTIVE, mark first_login=true so they reset password. */
    @Transactional
    private void handleEmployeeRehired(JsonNode node) {
        String tenantSchema = text(node, "tenantId");
        String employeeUuidStr = text(node.get("payload"), "employeeUuid");
        log.info("Processing EMPLOYEE_REHIRED for tenant: {}, employee: {}",
                tenantSchema, employeeUuidStr);

        if (employeeUuidStr == null) return;

        tenantRepository.findBySchemaName(tenantSchema).ifPresentOrElse(t -> {
            UUID employeeUuid = UUID.fromString(employeeUuidStr);
            userRepository.findByEmployeeAndTenant(employeeUuid, t.getId()).ifPresentOrElse(
                    user -> {
                        user.setUserStatus(User.UserStatus.ACTIVE);
                        user.setIsFirstLogin(true);              // force reset per SRS §14
                        user.setFailedLoginAttempts(0);
                        user.setLockedUntil(null);
                        userRepository.save(user);
                        log.info("User {} reactivated — password reset forced on first login",
                                user.getEmail());
                    },
                    () -> log.warn("EMPLOYEE_REHIRED: no user found for employee {} in tenant {} — " +
                            "new EMPLOYEE_CREATED should follow", employeeUuid, tenantSchema));
        }, () -> log.warn("EMPLOYEE_REHIRED: tenant {} not resolvable", tenantSchema));
    }

    // ─────────────────────────── util ───────────────────────────

    private static String text(JsonNode node, String field) {
        if (node == null) return null;
        JsonNode v = node.has(field) ? node.get(field) : null;
        return (v == null || v.isNull()) ? null : v.asText();
    }
}