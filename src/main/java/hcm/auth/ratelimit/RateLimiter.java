package hcm.auth.ratelimit;

import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * In-memory rate limiter using Bucket4j. Suitable for single-node dev.
 * When Redis is added back, this can be extended with a Redis-backed
 * ProxyManager for multi-node distributed rate limiting.
 */
@Component
@Order(1)
@Slf4j
public class RateLimiter {

    private final ConcurrentMap<String, Bucket> localBuckets = new ConcurrentHashMap<>();

    public ConsumptionProbe tryConsume(RateLimitPolicy policy, String key) {
        String compositeKey = policy.name() + ":" + key;
        Bucket bucket = localBuckets.computeIfAbsent(compositeKey,
                k -> Bucket.builder().addLimit(policy.bandwidth).build());
        return bucket.tryConsumeAndReturnRemaining(1);
    }
}
