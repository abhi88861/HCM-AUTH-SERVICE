package hcm.auth.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, UUID> {

    /**
     * Claim a batch of pending emails for this poll cycle.
     * Skips locked rows so multiple schedulers (multi-instance deployment)
     * don't double-send.
     */
    @Query(value = """
        SELECT * FROM hcm.email_outbox
        WHERE status IN ('QUEUED', 'RETRY')
          AND (next_attempt_at IS NULL OR next_attempt_at <= :now)
        ORDER BY created_at ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<EmailOutbox> claimDue(
            @Param("now")   LocalDateTime now,
            @Param("limit") int limit);
}
