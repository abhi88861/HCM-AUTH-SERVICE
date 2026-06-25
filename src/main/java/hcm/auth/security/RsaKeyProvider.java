package hcm.auth.security;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.*;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.UUID;

/**
 * Loads (or generates) the RSA keypair used to sign JWTs (RS256).
 *
 * Resolution order, all configurable:
 *   1. jwt.rsa.private-key-pem-file + jwt.rsa.public-key-pem-file  (prod)
 *   2. jwt.rsa.private-key-pem + jwt.rsa.public-key-pem            (envvar PEM string)
 *   3. Auto-generate an ephemeral 2048-bit keypair                 (dev / tests)
 *
 * The kid (key id) is stable across boots only when the keys come from outside;
 * a regenerated dev key gets a new kid each boot, which is fine because no one
 * caches a dev JWKS.
 */
@Component
@Slf4j
public class RsaKeyProvider {

    @Value("${jwt.rsa.private-key-pem:}")      private String privatePemInline;
    @Value("${jwt.rsa.public-key-pem:}")       private String publicPemInline;
    @Value("${jwt.rsa.private-key-pem-file:}") private String privatePemFile;
    @Value("${jwt.rsa.public-key-pem-file:}")  private String publicPemFile;
    @Value("${jwt.rsa.key-id:}")               private String configuredKid;

    private RSAPrivateKey privateKey;
    private RSAPublicKey  publicKey;
    private String        kid;

    @PostConstruct
    void init() throws Exception {
        String privatePem = readPemMaybe(privatePemInline, privatePemFile);
        String publicPem  = readPemMaybe(publicPemInline,  publicPemFile);

        if (privatePem != null && publicPem != null) {
            this.privateKey = parsePrivate(privatePem);
            this.publicKey  = parsePublic(publicPem);
            this.kid        = !configuredKid.isBlank() ? configuredKid : computeKid(publicKey);
            log.info("RS256 keypair loaded from configuration (kid={})", kid);
        } else {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            KeyPair pair = gen.generateKeyPair();
            this.privateKey = (RSAPrivateKey) pair.getPrivate();
            this.publicKey  = (RSAPublicKey)  pair.getPublic();
            this.kid        = "dev-" + UUID.randomUUID();
            log.warn("RS256 keypair NOT configured — generated an ephemeral 2048-bit dev key (kid={}). " +
                    "Tokens become invalid after restart. Set jwt.rsa.* in prod.", kid);
        }
    }

    public RSAPrivateKey privateKey() { return privateKey; }
    public RSAPublicKey  publicKey()  { return publicKey;  }
    public String        kid()        { return kid;        }

    // ─── helpers ──────────────────────────────────────────────────

    private static String readPemMaybe(String inline, String filePath) throws Exception {
        if (inline != null && !inline.isBlank()) return inline;
        if (filePath != null && !filePath.isBlank()) {
            return Files.readString(Path.of(filePath), StandardCharsets.UTF_8);
        }
        return null;
    }

    private static RSAPrivateKey parsePrivate(String pem) throws Exception {
        try (var reader = new PEMParser(new StringReader(pem))) {
            Object obj = reader.readObject();
            JcaPEMKeyConverter converter = new JcaPEMKeyConverter();
            if (obj instanceof PEMKeyPair kp) {
                return (RSAPrivateKey) converter.getPrivateKey(kp.getPrivateKeyInfo());
            }
            // Plain PKCS8
            if (obj instanceof org.bouncycastle.asn1.pkcs.PrivateKeyInfo pki) {
                return (RSAPrivateKey) converter.getPrivateKey(pki);
            }
            // Fallback for base64-encoded DER
            byte[] decoded = Base64.getMimeDecoder().decode(stripPem(pem));
            KeyFactory kf = KeyFactory.getInstance("RSA");
            return (RSAPrivateKey) kf.generatePrivate(new PKCS8EncodedKeySpec(decoded));
        }
    }

    private static RSAPublicKey parsePublic(String pem) throws Exception {
        byte[] decoded = Base64.getMimeDecoder().decode(stripPem(pem));
        KeyFactory kf = KeyFactory.getInstance("RSA");
        return (RSAPublicKey) kf.generatePublic(new X509EncodedKeySpec(decoded));
    }

    private static String stripPem(String pem) {
        return pem
                .replaceAll("-----BEGIN [^-]+-----", "")
                .replaceAll("-----END [^-]+-----",   "")
                .replaceAll("\\s",                    "");
    }

    private static String computeKid(RSAPublicKey key) throws NoSuchAlgorithmException {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(key.getEncoded());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, 16);
    }
}
