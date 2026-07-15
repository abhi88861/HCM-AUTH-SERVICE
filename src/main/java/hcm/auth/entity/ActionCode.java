package hcm.auth.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Extensible catalog of action verbs used in permission definitions.
 * Spec §A.4 / §A.17: VIEW, CREATE, UPDATE, DELETE, APPROVE, REJECT, etc.
 *
 * <p>Global table — lives in auth_db public schema, not per-tenant.</p>
 */
@Entity
@Table(name = "action_codes",
       uniqueConstraints = @UniqueConstraint(name = "uq_action_codes_code", columnNames = "code"))
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class ActionCode {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(length = 200)
    private String name;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @PrePersist
    protected void prePersist() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
