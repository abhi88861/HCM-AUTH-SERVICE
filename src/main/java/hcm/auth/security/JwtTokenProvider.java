package hcm.auth.security;

import hcm.auth.commons.HashUtil;
import hcm.auth.entity.User;
import io.jsonwebtoken.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * JWT issuer / verifier (RS256).
 *
 * Why asymmetric: every sibling microservice can verify tokens locally by
 * fetching our /.well-known/jwks.json — no need to call back here, no shared
 * HMAC secret.
 */
@Component
@Slf4j
public class JwtTokenProvider {

    private final RsaKeyProvider keys;
    private final long           accessTokenExpiryMs;
    private final long           refreshTokenExpiryMs;
    private final String         issuer;
    private final String         audience;

    public JwtTokenProvider(
            RsaKeyProvider keys,
            @Value("${jwt.access-token-expiry-ms}") long accessTokenExpiryMs,
            @Value("${jwt.refresh-token-expiry-ms}") long refreshTokenExpiryMs,
            @Value("${jwt.issuer:hcm-auth-service}") String issuer,
            @Value("${jwt.audience:hcm-platform}") String audience) {

        this.keys                 = keys;
        this.accessTokenExpiryMs  = accessTokenExpiryMs;
        this.refreshTokenExpiryMs = refreshTokenExpiryMs;
        this.issuer               = issuer;
        this.audience             = audience;
    }

    public String generateAccessToken(User user) {

        List<String> roles = user.getRoles().stream().map(r -> r.getName()).collect(Collectors.toList());
        List<String> permissions = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .map(p -> p.getName())
                .distinct()
                .collect(Collectors.toList());

        Date now = new Date();
        return Jwts.builder()
                .header().keyId(keys.kid()).and()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .audience().add(audience).and()
                .subject(user.getUuid().toString())
                .claim("tenant_id",
                       user.getTenantUuid() != null ? user.getTenantUuid().toString() : null)
                .claim("tenant_schema",
                       user.getTenant() != null ? user.getTenant().getSchemaName() : null)
                .claim("tenant_subdomain",
                       user.getTenant() != null ? user.getTenant().getSubdomain() : null)
                .claim("tenant_plan",
                       user.getTenant() != null ? user.getTenant().getPlan().name() : null)
                .claim("tenant_status",
                       user.getTenant() != null ? user.getTenant().getStatus().name() : null)
                .claim("trial_ends_at",
                       (user.getTenant() != null && user.getTenant().getTrialEndsAt() != null)
                               ? user.getTenant().getTrialEndsAt().toString() : null)
                .claim("email",       user.getEmail())
                .claim("full_name",   user.getFullName())
                .claim("side",        user.getSide().name())
                .claim("roles",       roles)
                .claim("permissions", permissions)
                .issuedAt(now)
                .notBefore(now)
                .expiration(new Date(now.getTime() + accessTokenExpiryMs))
                .signWith(keys.privateKey(), Jwts.SIG.RS256)
                .compact();
    }

    public String generateRefreshToken() {
        return HashUtil.secureRandomToken();
    }

    public long getAccessTokenExpiryMs()  { return accessTokenExpiryMs; }
    public long getRefreshTokenExpiryMs() { return refreshTokenExpiryMs; }

    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(keys.publicKey())
                .requireIssuer(issuer)
                .requireAudience(audience)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true;
        } catch (ExpiredJwtException e) {
            log.warn("JWT expired");
        } catch (JwtException e) {
            log.warn("JWT invalid: {}", e.getMessage());
        }
        return false;
    }

    public String getUserUuidFromToken(String token)    { return parseToken(token).getSubject(); }
    public String getTenantUuidFromToken(String token)  { return parseToken(token).get("tenant_id", String.class); }
    public String getTenantSchemaFromToken(String token){ return parseToken(token).get("tenant_schema", String.class); }
    public String getJtiFromToken(String token)         { return parseToken(token).getId(); }

    @SuppressWarnings("unchecked")
    public List<String> getRolesFromToken(String token) {
        return parseToken(token).get("roles", List.class);
    }
}
