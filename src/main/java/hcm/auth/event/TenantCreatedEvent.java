package hcm.auth.event;

import hcm.auth.entity.Tenant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Fired after a tenant has been fully provisioned (schema created, admin user
 * persisted, transaction committed). Sibling services subscribe to provision
 * their per-tenant schemas (Employee, Attendance, Payroll, …).
 *
 * Kept as a Spring ApplicationEvent; {@code KafkaTenantEventPublisher}
 * forwards to a topic when {@code hcm.kafka.enabled=true}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantCreatedEvent {
    private Tenant tenant;
    private String adminEmail;
    private String brandedUrl;
    private UUID   adminUserId;
}
