package hcm.auth.commons.entity;

import hcm.auth.commons.util.UuidV7;
import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Version;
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
 * Platform-wide superclass for every persistent business entity.
 *
 * <p>Implements ADR-0001 (UUID v7 as the only primary key) and the column contract
 * declared in spec section 5. Copied out of the former {@code hcm-common} shared
 * library so each service owns its own definition.</p>
 *
 * <p>Every business table in every service must extend this. Tenant-global tables
 * (plans, modules, features, etc.) live in the {@code platform} schema and may extend
 * this too — they just leave {@code tenantId} null.</p>
 */
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public abstract class BaseEntity {

    @Id
    @Column(name = "id", columnDefinition = "uuid", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", length = 100)
    private String tenantId;

    @Column(name = "branch_id", columnDefinition = "uuid")
    private UUID branchId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 30, nullable = false)
    private EntityStatus status;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted;

    @Column(name = "deleted_by", length = 100)
    private String deletedBy;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @CreatedBy
    @Column(name = "created_by", length = 100, updatable = false)
    private String createdBy;

    @LastModifiedBy
    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UuidV7.create();
        }
        if (this.status == null) {
            this.status = EntityStatus.ACTIVE;
        }
        if (this.isDeleted == null) {
            this.isDeleted = Boolean.FALSE;
        }
    }

    /** Mark this entity as soft-deleted. Pair with a repository save() to persist. */
    public void softDelete(String deletedByUserId) {
        this.isDeleted = Boolean.TRUE;
        this.deletedBy = deletedByUserId;
        this.deletedAt = LocalDateTime.now();
        this.status = EntityStatus.DELETED;
    }

    /** Reverse a soft delete. */
    public void restore() {
        this.isDeleted = Boolean.FALSE;
        this.deletedBy = null;
        this.deletedAt = null;
        this.status = EntityStatus.ACTIVE;
    }
}
