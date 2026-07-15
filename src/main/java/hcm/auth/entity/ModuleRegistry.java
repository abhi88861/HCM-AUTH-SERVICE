package hcm.auth.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Read-through cache of Billing Service's modules table.
 * Refreshed via SUBSCRIPTION/MODULE Kafka events.
 * Used only for validation UX — never source of truth.
 * Spec §A.4.
 */
@Entity
@Table(name = "module_registry")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class ModuleRegistry {

    @Id
    @Column(name = "module_code", length = 100)
    private String moduleCode;

    @Column(name = "display_name", length = 200)
    private String displayName;

    @Column(name = "owning_service", length = 100)
    private String owningService;

    @Column(name = "synced_at")
    private LocalDateTime syncedAt;
}
