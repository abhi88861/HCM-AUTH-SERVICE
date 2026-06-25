package hcm.auth.security;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Standard JWKS document so sibling services can verify our RS256 JWTs
 * without a callback. Cached aggressively — keypair only changes on rotation.
 *
 * Spec: https://datatracker.ietf.org/doc/html/rfc7517
 */
@RestController
@RequestMapping("/api/auth/.well-known")
@RequiredArgsConstructor
public class JwksController {

    private final RsaKeyProvider keys;

    @GetMapping(value = "/jwks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> jwks() {
        RSAPublicKey pk = keys.publicKey();
        Map<String, Object> jwk = Map.of(
                "kty", "RSA",
                "use", "sig",
                "alg", "RS256",
                "kid", keys.kid(),
                "n",   b64Url(pk.getModulus().toByteArray()),
                "e",   b64Url(pk.getPublicExponent().toByteArray())
        );
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .body(Map.of("keys", List.of(jwk)));
    }

    private static String b64Url(byte[] bytes) {
        // Strip leading sign byte that BigInteger.toByteArray() may add.
        int start = 0;
        while (start < bytes.length - 1 && bytes[start] == 0) start++;
        byte[] trimmed = new byte[bytes.length - start];
        System.arraycopy(bytes, start, trimmed, 0, trimmed.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(trimmed);
    }
}
