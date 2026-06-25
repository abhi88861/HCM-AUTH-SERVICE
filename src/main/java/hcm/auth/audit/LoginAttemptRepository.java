package hcm.auth.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.UUID;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, UUID> {

    @Query("""
        SELECT la FROM LoginAttempt la
        WHERE (:tenantId IS NULL OR la.user.tenant.id = :tenantId)
          AND (:fromDate IS NULL OR la.createdAt >= :fromDate)
          AND (:toDate   IS NULL OR la.createdAt <= :toDate)
    """)
    Page<LoginAttempt> searchByTenant(
            @Param("tenantId") UUID tenantId,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate")   LocalDateTime toDate,
            Pageable pageable);
}
