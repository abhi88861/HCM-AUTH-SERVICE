package hcm.auth.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Append-only audit trail for every impersonation session.
 * Spec §A.4: mandatory, cannot be disabled — every impersonation
 * session writes who, whom, when, reason, IP.
 */
@Entity
@Table(name = "impersonation_audit")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class ImpersonationAudit {

    @Id
    private UUID id;

    @Column(name = "impersonator_platform_user_id", nullable = false)
    private UUID impersonatorPlatformUserId;

    @Column(name = "target_user_id", nullable = false)
    private UUID targetUserId;

    @Column(name = "target_tenant_id", nullable = false, length = 100)
    private String targetTenantId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "session_token_jti", length = 200)
    private String sessionTokenJti;

    @Column(name = "started_at", nullable = false)
    @Builder.Default
    private LocalDateTime startedAt = LocalDateTime.now();

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    @Column(name = "ip_address", length = 50)
    private String ipAddress;

    @PrePersist
    protected void prePersist() {
        if (id == null) id = UUID.randomUUID();
        if (startedAt == null) startedAt = LocalDateTime.now();
    }
}
