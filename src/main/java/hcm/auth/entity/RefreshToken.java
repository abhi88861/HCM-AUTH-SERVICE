package hcm.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.auth.commons.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Refresh-token row — one per active session. The token is the SHA-256 hash;
 * the raw secret only lives in the {@code hcm_refresh} httpOnly cookie.
 */
@Entity
@Table(name = "refresh_tokens", indexes = {
    @Index(name = "idx_refresh_token_user_revoked", columnList = "user_id, revoked")
})
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class RefreshToken extends BaseEntity {

    /** FK column. Always read/written directly; {@link #user} is a lazy nav. */
    @Column(name = "user_id", columnDefinition = "uuid", nullable = false)
    private UUID userId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private User user;

    @Column(name = "token_hash", unique = true, nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    @Builder.Default
    private boolean revoked = false;

    /** User-Agent captured at issue time. Null when not captured. */
    @Column(name = "user_agent", length = 500)
    private String userAgent;

    /** Source IP captured at issue time. */
    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    /** Updated each time this refresh token successfully rotates. */
    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    public boolean isExpired() {
        return LocalDateTime.now().isAfter(expiresAt);
    }

    public boolean isValid() {
        return !revoked && !isExpired();
    }

    /** Legacy accessor — delegates to {@link BaseEntity#getId()}. */
    public java.util.UUID getUuid() { return getId(); }
}
