package hcm.auth.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Per-tenant SSO configuration — SAML 2.0 or OIDC.
 * Gated by AUTH.SSO plan feature. Enterprise-plan only.
 * Spec §A.4.
 */
@Entity
@Table(name = "sso_configurations",
       uniqueConstraints = @UniqueConstraint(
           name = "uq_sso_configurations_tenant_id",
           columnNames = "tenant_id"))
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class SsoConfiguration {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, unique = true, length = 100)
    private String tenantId;

    /** SAML or OIDC */
    @Column(name = "provider_type", length = 20)
    private String providerType;

    @Column(name = "metadata_url", length = 500)
    private String metadataUrl;

    @Column(name = "client_id", length = 300)
    private String clientId;

    /** AES-256 encrypted at rest */
    @Column(name = "client_secret_encrypted", length = 500)
    private String clientSecretEncrypted;

    @Column(name = "is_enabled", nullable = false)
    @Builder.Default
    private Boolean isEnabled = false;

    @Column(name = "created_at")
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    @Builder.Default
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PrePersist
    protected void prePersist() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
