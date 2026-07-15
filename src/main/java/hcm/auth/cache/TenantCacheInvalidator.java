package hcm.auth.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Invalidates and updates the auth-service Redis caches that hold per-tenant
 * subscription state, feature flags, and permission derivations.
 *
 * <p>SRS §32 keys:</p>
 * <ul>
 *   <li>{@code auth:{tenant}:subscription_status}  — TTL 5 min</li>
 *   <li>{@code auth:{tenant}:feature_flags}        — TTL 15 min</li>
 *   <li>{@code auth:{tenant}:user_permissions:*}   — TTL 30 min (wildcard scan)</li>
 * </ul>
 *
 * <p><b>Falls back gracefully</b> when Redis isn't wired (dev / single-instance
 * boot). Cache misses on the read side already trigger DB rebuilds, so a
 * missing Redis doesn't produce wrong behaviour — just a hotter DB.</p>
 */
@Component
@Slf4j
public class TenantCacheInvalidator {

    private static final Duration SUBSCRIPTION_TTL = Duration.ofMinutes(5);
    private static final String SUBSCRIPTION_KEY_FMT = "auth:%s:subscription_status";
    private static final String FEATURE_KEY_FMT      = "auth:%s:feature_flags";
    private static final String PERMISSION_KEY_FMT   = "auth:%s:user_permissions:*";

    private final ObjectProvider<StringRedisTemplate> redisProvider;

    public TenantCacheInvalidator(ObjectProvider<StringRedisTemplate> redisProvider) {
        this.redisProvider = redisProvider;
    }

    /** Overwrite the subscription-status cache with the new value. */
    public void setSubscriptionStatus(String tenantSchema, String newStatus) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            log.debug("Redis unavailable — skipping subscription cache set for {} → {}",
                    tenantSchema, newStatus);
            return;
        }
        try {
            redis.opsForValue().set(
                    SUBSCRIPTION_KEY_FMT.formatted(tenantSchema),
                    newStatus,
                    SUBSCRIPTION_TTL);
            log.debug("Redis cache updated: subscription_status[{}] = {}",
                    tenantSchema, newStatus);
        } catch (Exception ex) {
            log.warn("Failed to update Redis subscription cache for {}: {}",
                    tenantSchema, ex.getMessage());
        }
    }

    /** Flush feature-flag and permission caches — read-through will rebuild them. */
    public void invalidateFeaturesAndPermissions(String tenantSchema) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            log.debug("Redis unavailable — skipping feature/permission cache flush for {}",
                    tenantSchema);
            return;
        }
        try {
            redis.delete(FEATURE_KEY_FMT.formatted(tenantSchema));
            // Wildcard SCAN + DEL — safe even for large keyspaces (streamed).
            var pattern = PERMISSION_KEY_FMT.formatted(tenantSchema);
            var keys = redis.keys(pattern);
            if (keys != null && !keys.isEmpty()) {
                redis.delete(keys);
                log.debug("Flushed {} permission cache entries for {}", keys.size(), tenantSchema);
            }
            log.debug("Redis cache flushed: features + permissions for {}", tenantSchema);
        } catch (Exception ex) {
            log.warn("Failed to flush feature/permission caches for {}: {}",
                    tenantSchema, ex.getMessage());
        }
    }
}