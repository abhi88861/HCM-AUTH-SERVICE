package hcm.auth.audit;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.commons.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/**
 * Platform-wide audit row. Captures actor + tenant + action + resource +
 * metadata for any auditable operation.
 *
 * <p>Tenant/user FKs are nullable: failed-login rows from anonymous traffic
 * have neither.</p>
 */
@Entity
@Table(name = "audit_logs")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class AuditLog extends BaseEntity {

    /** FK to {@code tenants(id)} — nullable for cross-tenant platform events. */
    @Column(name = "tenant_fk", columnDefinition = "uuid")
    private UUID tenantFk;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_fk", insertable = false, updatable = false)
    private Tenant tenant;

    /** FK to {@code users(id)} — nullable for failures before user resolution. */
    @Column(name = "user_id", columnDefinition = "uuid")
    private UUID userId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private User user;

    /** Snapshot of the actor's email at write time — survives user deletion. */
    @Column(name = "actor_email", length = 255)
    private String actorEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 60)
    private AuditAction action;

    @Column(name = "resource_type", length = 60)
    private String resourceType;

    @Column(name = "resource_id", length = 100)
    private String resourceId;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 500)
    private String userAgent;

    @Column(name = "metadata_json", columnDefinition = "TEXT")
    private String metadataJson;

    /** Legacy accessor — delegates to {@link hcm.auth.commons.entity.BaseEntity#getId()}. */
    public java.util.UUID getUuid() { return getId(); }
}
