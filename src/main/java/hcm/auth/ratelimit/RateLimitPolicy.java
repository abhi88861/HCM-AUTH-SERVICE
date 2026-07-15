package hcm.auth.ratelimit;

import java.time.Duration;

/**
 * Centralised rate-limit policies. Numbers come from the production spec:
 *
 * <pre>
 *   LOGIN              5 / 15 min per (IP + email)
 *   SIGNUP             3 / hour   per IP
 *   FORGOT_PASSWORD    3 / hour   per email
 *   API_GENERAL      100 / min    per user
 * </pre>
 *
 * <p>The filter picks the right policy + key resolver per route. Semantics
 * are fixed-window (Redis {@code INCR + EXPIRE}), which is adequate for
 * pre-authentication defenses and is trivially multi-pod safe.</p>
 */
public enum RateLimitPolicy {

    LOGIN          ( 5, Duration.ofMinutes(15)),
    SIGNUP         ( 3, Duration.ofHours(1)),
    FORGOT_PASSWORD( 3, Duration.ofHours(1)),
    API_GENERAL    (100, Duration.ofMinutes(1));

    public final int capacity;
    public final Duration period;

    RateLimitPolicy(int capacity, Duration period) {
        this.capacity = capacity;
        this.period   = period;
    }
}
