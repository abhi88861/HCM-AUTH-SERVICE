package hcm.auth.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    @Query("""
        SELECT a FROM AuditLog a
        WHERE (:tenantId IS NULL OR a.tenant.id = :tenantId)
          AND (:action   IS NULL OR a.action     = :action)
          AND (:search   IS NULL
                OR LOWER(a.actorEmail)  LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(a.resourceId)  LIKE LOWER(CONCAT('%', :search, '%')))
    """)
    Page<AuditLog> search(
            @Param("tenantId") UUID tenantId,
            @Param("action")   AuditAction action,
            @Param("search")   String search,
            Pageable pageable);

    @Query("""
        SELECT a FROM AuditLog a
        WHERE (:tenantId IS NULL OR a.tenant.id = :tenantId)
          AND (:action   IS NULL OR a.action     = :action)
          AND (:search   IS NULL
                OR LOWER(a.actorEmail)  LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(a.resourceId)  LIKE LOWER(CONCAT('%', :search, '%')))
          AND (:fromDate IS NULL OR a.createdAt >= :fromDate)
          AND (:toDate   IS NULL OR a.createdAt <= :toDate)
    """)
    Page<AuditLog> searchWithDates(
            @Param("tenantId") UUID tenantId,
            @Param("action")   AuditAction action,
            @Param("search")   String search,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate")   LocalDateTime toDate,
            Pageable pageable);
}
