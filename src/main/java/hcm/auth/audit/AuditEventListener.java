package hcm.auth.audit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuditEventListener {

    private final AuditLogRepository repository;
    private final AuditService       auditService;

    /**
     * Independent transaction so audit writes survive a rolled-back parent
     * (e.g. login failure transaction). Async keeps audit writes off the
     * request-handling hot path.
     */
    @Async
    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(AuditEvent event) {
        try {
            repository.save(AuditLog.builder()
                    .tenantFk(event.getTenant() != null ? event.getTenant().getId() : null)
                    .tenant(event.getTenant())
                    .userId(event.getUser() != null ? event.getUser().getId() : null)
                    .user(event.getUser())
                    .actorEmail(event.getActorEmail())
                    .action(event.getAction())
                    .resourceType(event.getResourceType())
                    .resourceId(event.getResourceId())
                    .ipAddress(event.getIpAddress())
                    .userAgent(event.getUserAgent())
                    .metadataJson(auditService.toJson(event.getMetadata()))
                    .build());
        } catch (Exception ex) {
            log.error("Audit write failed for {}: {}", event.getAction(), ex.getMessage());
        }
    }
}
