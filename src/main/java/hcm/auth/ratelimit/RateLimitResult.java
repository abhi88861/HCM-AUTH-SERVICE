package hcm.auth.ratelimit;

/**
 * Result of a single rate-limit consumption attempt.
 *
 * @param allowed             whether the request is under the limit
 * @param remaining           tokens left in the window (0 when exhausted)
 * @param retryAfterSeconds   seconds until the window resets — used to set
 *                            the {@code Retry-After} header on 429 responses
 */
public record RateLimitResult(boolean allowed, long remaining, long retryAfterSeconds) {

    public static RateLimitResult allow(long remaining) {
        return new RateLimitResult(true, remaining, 0);
    }

    public static RateLimitResult deny(long retryAfterSeconds) {
        return new RateLimitResult(false, 0, Math.max(1, retryAfterSeconds));
    }
}
