package hcm.auth.audit;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.auth.entity.User;
import hcm.auth.commons.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/**
 * One row per login attempt — basis for the rate limiter, the locked-account
 * heuristic, and the security audit trail. {@code user} is nullable: bad-email
 * attempts have nothing to attribute to.
 */
@Entity
@Table(name = "login_attempts")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class LoginAttempt extends BaseEntity {

    @Column(name = "user_id", columnDefinition = "uuid")
    private UUID userId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private User user;

    @Column(nullable = false, length = 255)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private User.UserSide side;

    @Column(nullable = false)
    private boolean success;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_reason", length = 100)
    private FailureReason failureReason;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 500)
    private String userAgent;

    /** Legacy accessor — delegates to {@link hcm.auth.commons.entity.BaseEntity#getId()}. */
    public java.util.UUID getUuid() { return getId(); }

    public enum FailureReason {
        OK,                  // success — failureReason null is fine, but OK helps reads
        NO_SUCH_USER,
        BAD_PASSWORD,
        ACCOUNT_LOCKED,
        ACCOUNT_INACTIVE,
        TENANT_SUSPENDED,
        MFA_REQUIRED,
        MFA_BAD_CODE
    }
}
