package hcm.auth.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks revoked access-token JTIs until their natural expiry.
 * Currently in-memory only (single-node). When Redis is added back,
 * extend with StringRedisTemplate for multi-instance support.
 */
@Component
@Slf4j
public class JtiRevocationStore {

    /** In-memory set — NOT shared across instances. */
    private final Set<String> revokedJtis = ConcurrentHashMap.newKeySet();

    public void revoke(String jti, Duration remaining) {
        if (jti == null || jti.isBlank()) return;
        revokedJtis.add(jti);
    }

    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) return false;
        return revokedJtis.contains(jti);
    }
}
