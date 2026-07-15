package hcm.auth.security;

import hcm.auth.entity.User;
import hcm.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.UUID;

/**
 * Revokes all active user sessions for a tenant. Used by:
 * <ul>
 *   <li>{@link hcm.auth.event.AuthKafkaConsumers} on TENANT_SUSPENDED /
 *       SUBSCRIPTION_EXPIRED — everyone in the tenant needs to be logged out.</li>
 *   <li>{@link hcm.auth.event.AuthKafkaConsumers} on EMPLOYEE_TERMINATED —
 *       just the terminated user's sessions.</li>
 * </ul>
 *
 * <p>Approach: bump the user's {@code tokenVersion} field so all issued JWTs
 * for that user fail signature-side check (JWT validator compares
 * {@code tokenVersion} claim with the DB value). This is O(1) per user and
 * doesn't require a token catalogue.</p>
 *
 * <p><b>SRS §14:</b> "on logout all devices: increment a token_version in Redis —
 * invalidates all issued tokens" — we implement the same pattern on the DB
 * side too, so revocation survives Redis restart.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TenantSessionRevoker {

    private final UserRepository        userRepository;
    private final JtiRevocationStore    jtiRevocationStore;
    private final TokenVersionStore     tokenVersionStore;

    /**
     * Bump token_version for every user in a tenant. Tenant-scale bulk
     * revocations rely on natural JWT expiry to propagate to already-issued
     * tokens; per-user Redis fan-out would be O(N) with N possibly in the
     * thousands, so we accept up-to-JWT-TTL delay for this rare admin action.
     */
    @Transactional
    public int revokeAllForTenant(UUID tenantFk) {
        int updated = userRepository.bumpTokenVersionForTenant(tenantFk);
        log.info("Revoked all sessions for tenant {} — {} users affected", tenantFk, updated);
        return updated;
    }

    /** Bump token_version for a single user and publish the new version to Redis. */
    @Transactional
    public void revokeAllForUser(UUID userId) {
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            log.warn("revokeAllForUser: user {} not found", userId);
            return;
        }
        long newVersion = user.getTokenVersion() + 1;
        user.setTokenVersion(newVersion);
        userRepository.save(user);
        tokenVersionStore.publish(user.getUuid(), newVersion);
        log.info("Revoked all sessions for user {} (email={})", userId, user.getEmail());
    }

    /**
     * Blacklist a specific JWT id (e.g. a still-live impersonation token whose
     * DB session row just aged out). Adds to the {@link JtiRevocationStore} —
     * every subsequent request presenting this jti is rejected.
     */
    public void blacklistJti(String jti, Duration remaining) {
        jtiRevocationStore.revoke(jti, remaining);
    }
}