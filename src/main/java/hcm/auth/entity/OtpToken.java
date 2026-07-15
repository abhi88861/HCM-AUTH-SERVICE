package hcm.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.auth.commons.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Short-lived single-use OTP — signup verification, MFA email codes, password
 * resets. The plaintext code never lands on disk; only its SHA-256 hash does.
 */
@Entity
@Table(name = "otp_tokens", indexes = {
    @Index(name = "idx_otp_user_purpose", columnList = "user_id, purpose"),
    @Index(name = "idx_otp_expires_at",   columnList = "expires_at")
})
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class OtpToken extends BaseEntity {

    public static final int MAX_ATTEMPTS = 5;

    @Column(name = "user_id", columnDefinition = "uuid", nullable = false)
    private UUID userId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private User user;

    /** SHA-256 hex of OTP — plaintext never persisted. */
    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OtpPurpose purpose;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    @Builder.Default
    private boolean used = false;

    @Column(nullable = false)
    @Builder.Default
    private int attempts = 0;

    public boolean isExpired() {
        return LocalDateTime.now().isAfter(expiresAt);
    }

    public boolean isExhausted() {
        return attempts >= MAX_ATTEMPTS;
    }

    public boolean isValid() {
        return !used && !isExpired() && !isExhausted();
    }

    /** Legacy accessor — delegates to {@link hcm.auth.commons.entity.BaseEntity#getId()}. */
    public java.util.UUID getUuid() { return getId(); }

    public enum OtpPurpose {
        LOGIN,
        MFA,
        RESET_PASSWORD,
        EMAIL_VERIFICATION
    }
}
