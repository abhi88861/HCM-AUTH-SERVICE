package hcm.auth.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Purges expired sessions from DB (Redis handles its own TTL expiry).
 * Spec §A.23.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SessionCleanupJob {

    private final JdbcTemplate jdbcTemplate;

    /** Runs every hour — cleans expired + revoked sessions older than 7 days. */
    @Scheduled(cron = "0 0 * * * *")
    public void cleanupExpiredSessions() {
        try {
            // Clean from per-tenant schemas — iterate known schemas
            // For Phase 1, clean from the platform schema
            int deleted = jdbcTemplate.update(
                "DELETE FROM hcm.refresh_tokens WHERE revoked = TRUE AND created_at < NOW() - INTERVAL '7 days'");
            if (deleted > 0) {
                log.info("SessionCleanupJob: purged {} expired/revoked refresh tokens", deleted);
            }
        } catch (Exception e) {
            log.error("SessionCleanupJob failed: {}", e.getMessage(), e);
        }
    }
}
