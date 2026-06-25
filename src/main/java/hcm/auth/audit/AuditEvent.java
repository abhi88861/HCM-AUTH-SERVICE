package hcm.auth.audit;

import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.util.Map;

/**
 * Spring {@code ApplicationEvent} payload — any service can publish one of
 * these and the AuditEventListener writes it to the audit_logs table.
 *
 * The publisher does NOT need to be transactional; the listener uses
 * REQUIRES_NEW so audit writes never block on a rolled-back parent.
 */
@Data
@Builder
@AllArgsConstructor
public class AuditEvent {
    private AuditAction       action;
    private Tenant            tenant;        // nullable
    private User              user;          // nullable
    private String            actorEmail;
    private String            resourceType;
    private String            resourceId;
    private String            ipAddress;
    private String            userAgent;
    private Map<String, ?>    metadata;
}
