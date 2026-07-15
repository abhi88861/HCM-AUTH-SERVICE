package hcm.auth.ratelimit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Fixed-window rate limiter backed by Redis so every auth-service instance
 * shares the same counter — a single (policy, key) tuple is enforced
 * uniformly across pods.
 *
 * <p>Algorithm:</p>
 * <ol>
 *   <li>{@code INCR hcm:ratelimit:{policy}:{key}} → returns the new count.</li>
 *   <li>If the key was just created (count == 1) or has no TTL for any
 *       reason, {@code EXPIRE} it to {@link RateLimitPolicy#period}. The
 *       TTL guarantees the window closes even if a prior process crashed
 *       between INCR and EXPIRE.</li>
 *   <li>If {@code count > capacity}, deny with a Retry-After hint derived
 *       from the current TTL.</li>
 * </ol>
 *
 * <p><b>Failure mode:</b> Redis errors fail <i>open</i>. Rate limiting is a
 * defense-in-depth measure; the login-attempt lockout in
 * {@code LoginAttemptService} is the second line.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimiter {

    private static final String KEY_PREFIX = "hcm:ratelimit:";

    private final StringRedisTemplate redis;

    public RateLimitResult tryConsume(RateLimitPolicy policy, String key) {
        String redisKey = KEY_PREFIX + policy.name() + ":" + key;
        try {
            Long count = redis.opsForValue().increment(redisKey);
            if (count == null) {
                return RateLimitResult.allow(policy.capacity);
            }

            // Ensure the key has a TTL — either because we just created it, or
            // as a defensive re-arm if a prior INCR left it without one.
            Long ttlSeconds = redis.getExpire(redisKey);
            if (count == 1L || ttlSeconds == null || ttlSeconds <= 0) {
                redis.expire(redisKey, policy.period);
                ttlSeconds = policy.period.toSeconds();
            }

            if (count > policy.capacity) {
                return RateLimitResult.deny(ttlSeconds);
            }

            return RateLimitResult.allow(Math.max(0, policy.capacity - count));
        } catch (Exception ex) {
            log.warn("Rate-limiter Redis error for {}={} — failing open: {}",
                    policy, key, ex.getMessage());
            return RateLimitResult.allow(policy.capacity);
        }
    }
}
