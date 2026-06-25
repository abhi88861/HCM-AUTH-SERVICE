package hcm.auth.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Refill;

import java.time.Duration;

/**
 * Centralised buckets. Numbers come from the production spec:
 *
 *   LOGIN              5 / 15 min per (IP + email)
 *   SIGNUP             3 / hour   per IP
 *   FORGOT_PASSWORD    3 / hour   per email
 *   API_GENERAL       100 / min   per user
 *
 * Each route's filter picks the right policy + key resolver.
 */
public enum RateLimitPolicy {

    LOGIN          ( 5, Duration.ofMinutes(15)),
    SIGNUP         ( 3, Duration.ofHours(1)),
    FORGOT_PASSWORD( 3, Duration.ofHours(1)),
    API_GENERAL    (100, Duration.ofMinutes(1));

    public final Bandwidth bandwidth;

    RateLimitPolicy(int capacity, Duration period) {
        this.bandwidth = Bandwidth.classic(capacity, Refill.intervally(capacity, period));
    }
}
