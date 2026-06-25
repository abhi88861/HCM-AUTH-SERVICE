package hcm.auth.event;

import hcm.auth.entity.Tenant;
import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * Fired after a tenant has been fully provisioned (schema created, admin user
 * persisted, transaction committed). Sibling services subscribe to provision
 * their per-tenant schemas (Employee, Attendance, Payroll, …).
 *
 * Kept as a Spring ApplicationEvent for now; KafkaTenantCreatedPublisher
 * forwards to a topic when {@code kafka.enabled=true}.
 */
@Data
@AllArgsConstructor
public class TenantCreatedEvent {
    private Tenant tenant;
    private String adminEmail;
    private String brandedUrl;
}
