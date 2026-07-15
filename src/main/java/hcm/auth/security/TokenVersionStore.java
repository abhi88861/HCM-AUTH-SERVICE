package hcm.auth.security;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/**
 * Publishes the authoritative {@code users.token_version} to Redis so the
 * gateway can enforce SRS §14 "logout all devices". Called by any code path
 * that bumps the DB column:
 *
 * <ul>
 *   <li>{@link TenantSessionRevoker} — logout-all-devices / EMPLOYEE_TERMINATED</li>
 *   <li>Password reset in {@code TenantAuthServiceImpl}</li>
 *   <li>Kafka consumer on EMPLOYEE_TERMINATED / TENANT_SUSPENDED</li>
 * </ul>
 *
 * <p>Key: {@code hcm:tokver:{userUuid}} → decimal string of the newest version.<br>
 * TTL: 25 hours — must be safely greater than any issued JWT lifetime so an
 * older JWT with a stale token_ver can always be caught by comparison.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TokenVersionStore {

    private static final String KEY_PREFIX = "hcm:tokver:";
    private static final Duration TTL = Duration.ofHours(25);

    private final StringRedisTemplate redis;

    public void publish(UUID userUuid, long tokenVersion) {
        if (userUuid == null) return;
        try {
            redis.opsForValue().set(KEY_PREFIX + userUuid, Long.toString(tokenVersion), TTL);
        } catch (Exception ex) {
            // Log-and-continue: revocation degrades to "wait for JWT expiry"
            // rather than blocking the operation that triggered the bump.
            log.warn("Failed to publish token version for user {} to Redis: {}",
                    userUuid, ex.getMessage());
        }
    }
}
