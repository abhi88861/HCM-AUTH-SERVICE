package hcm.auth.commons;



import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Base class for ALL entities.
 *
 * ID Strategy:
 *   id   (Long / BIGINT)  → internal PK, used for DB joins, never exposed in API
 *   uuid (UUID v7)        → external ID, exposed in all API responses
 *
 * UUID v7 = time-ordered (sortable) unlike random UUID v4.
 * Better index performance, better for distributed systems.
 */
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", updatable = false, nullable = false)
    private Long id;

    // UUID v7 — time-ordered, unique, safe to expose in APIs
    @Column(name = "uuid", unique = true, nullable = false,
            updatable = false, length = 36)
    private UUID uuid;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @CreatedBy
    @Column(name = "created_by", updatable = false, length = 100)
    private String createdBy;

    @LastModifiedBy
    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    // Auto-generate UUID v7 before persisting
    @PrePersist
    protected void prePersist() {
        if (this.uuid == null) {
            this.uuid = UuidCreator.getTimeOrderedEpoch(); // UUID v7
        }
    }
}