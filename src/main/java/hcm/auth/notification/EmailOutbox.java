package hcm.auth.notification;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hcm.auth.entity.Tenant;
import hcm.auth.commons.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Outbound mail queue. {@link NotificationService} writes here at enqueue,
 * {@link EmailOutboxScheduler} flips status → SENT/RETRY/FAILED.
 */
@Entity
@Table(name = "email_outbox")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class EmailOutbox extends BaseEntity {

    @Column(name = "tenant_fk", columnDefinition = "uuid")
    private UUID tenantFk;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_fk", insertable = false, updatable = false)
    private Tenant tenant;

    @Column(name = "to_address", nullable = false, length = 320)
    private String toAddress;

    @Column(name = "cc_addresses", columnDefinition = "TEXT")
    private String ccAddresses;

    @Column(name = "bcc_addresses", columnDefinition = "TEXT")
    private String bccAddresses;

    @Column(name = "from_address", nullable = false, length = 320)
    private String fromAddress;

    @Column(name = "from_name", length = 200)
    private String fromName;

    @Column(name = "reply_to", length = 320)
    private String replyTo;

    @Column(name = "template_name", nullable = false, length = 100)
    private String templateName;

    @Column(nullable = false, length = 500)
    private String subject;

    @Column(name = "body_html", nullable = false, columnDefinition = "TEXT")
    private String bodyHtml;

    @Column(name = "body_text", columnDefinition = "TEXT")
    private String bodyText;

    @Column(name = "variables_json", columnDefinition = "TEXT")
    private String variablesJson;

    @Column(name = "logo_s3_key", length = 500)
    private String logoS3Key;

    @Enumerated(EnumType.STRING)
    @Column(name = "email_status", nullable = false, length = 20)
    @Builder.Default
    private EmailStatus emailStatus = EmailStatus.QUEUED;

    @Column(nullable = false)
    @Builder.Default
    private int attempts = 0;

    @Column(name = "max_attempts", nullable = false)
    @Builder.Default
    private int maxAttempts = 5;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    @Column(name = "last_attempt_at")
    private LocalDateTime lastAttemptAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    public java.util.UUID getUuid() { return getId(); }

    public enum EmailStatus { QUEUED, SENT, RETRY, FAILED }
}
