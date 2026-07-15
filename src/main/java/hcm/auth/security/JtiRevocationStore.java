package hcm.auth.security;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Tracks revoked access-token JTIs until their natural expiry using Redis so
 * every auth-service instance — and the gateway — sees the same revocation
 * state.
 *
 * <p>Key format: {@code hcm:revoked_jti:{jti}} → {@code "1"} with TTL equal to
 * the JWT's remaining lifetime. Once the TTL fires, the JWT itself is also
 * expired, so the key can safely drop.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JtiRevocationStore {

    private static final String KEY_PREFIX = "hcm:revoked_jti:";
    private static final Duration MIN_TTL = Duration.ofSeconds(30);

    private final StringRedisTemplate redis;

    public void revoke(String jti, Duration remaining) {
        if (jti == null || jti.isBlank()) return;
        Duration ttl = (remaining == null || remaining.isNegative() || remaining.isZero())
                ? MIN_TTL : remaining;
        try {
            redis.opsForValue().set(KEY_PREFIX + jti, "1", ttl);
        } catch (Exception ex) {
            log.warn("Failed to publish revoked JTI {} to Redis: {}", jti, ex.getMessage());
        }
    }

    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) return false;
        try {
            return Boolean.TRUE.equals(redis.hasKey(KEY_PREFIX + jti));
        } catch (Exception ex) {
            // Fail-open: an outage of Redis must not lock users out entirely.
            log.warn("Redis JTI lookup failed for {} — failing open: {}", jti, ex.getMessage());
            return false;
        }
    }
}
