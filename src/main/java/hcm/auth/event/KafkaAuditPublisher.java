package hcm.auth.event;

import hcm.auth.audit.AuditEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Audit event publisher — logs events locally.
 * When Kafka is added back, replace with KafkaTemplate publishing.
 * The DB audit listener still writes to the audit_events table regardless.
 */
@Component
@Slf4j
public class KafkaAuditPublisher {

    @Async
    @EventListener
    public void on(AuditEvent event) {
        log.debug("AuditEvent: action={}, actor={}, resource={}:{}",
                event.getAction(), event.getActorEmail(),
                event.getResourceType(), event.getResourceId());
    }
}
