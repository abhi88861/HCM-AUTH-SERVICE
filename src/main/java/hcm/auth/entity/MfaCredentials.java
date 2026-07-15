package hcm.auth.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Per-user MFA (TOTP) credentials — dedicated table per spec §A.4.
 * TOTP secret is AES-256 encrypted at rest.
 * Backup codes are hashed (not plaintext JSON).
 *
 * <p>One-to-one with tenant {@code users} table.</p>
 */
@Entity
@Table(name = "mfa_credentials",
       uniqueConstraints = @UniqueConstraint(
           name = "uq_mfa_credentials_user_id",
           columnNames = "user_id"))
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class MfaCredentials {

    @Id
    private UUID id;

    @Column(name = "tenant_id", length = 100)
    private String tenantId;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    /** AES-256 encrypted TOTP secret */
    @Column(name = "totp_secret_encrypted", nullable = false, length = 500)
    private String totpSecretEncrypted;

    /** JSONB: array of hashed backup codes (single-use) */
    @Column(name = "backup_codes_hash", columnDefinition = "JSONB")
    private String backupCodesHash;

    @Column(name = "enabled_at")
    private LocalDateTime enabledAt;

    @Column(name = "disabled_at")
    private LocalDateTime disabledAt;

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
