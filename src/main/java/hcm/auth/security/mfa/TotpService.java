package hcm.auth.security.mfa;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import hcm.auth.commons.HashUtil;
import hcm.auth.entity.User;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.code.DefaultCodeVerifier;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.exceptions.QrGenerationException;
import dev.samstevens.totp.qr.QrData;
import dev.samstevens.totp.qr.ZxingPngQrGenerator;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import dev.samstevens.totp.secret.SecretGenerator;
import dev.samstevens.totp.time.SystemTimeProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.*;

/**
 * RFC 6238 TOTP via Google Authenticator / Authy / 1Password.
 *
 * Setup flow:
 *   1. setupTotp(user)  → returns shared secret + otpauth URI + PNG QR data URL.
 *      The user scans the QR in their authenticator app.
 *   2. confirmTotp(user, code) → user types the 6-digit code from the app.
 *      If valid, persist mfaEnabled=true + mfaMethod=TOTP + generate backup
 *      codes (one-time, single-use).
 *
 * Verify flow (during login):
 *   verify(user, code) accepts both the live 6-digit code and any unused
 *   backup code. Backup codes are consumed on use.
 *
 * Backup codes are hashed at rest with the same SHA-256 helper used for OTP /
 * refresh-token hashing — never stored as plaintext.
 *
 * NOTE: Explicit imports are used instead of a wildcard (dev.samstevens.totp.code.*)
 * to prevent the compiler from resolving CodeVerifier to the identically-named
 * interface in spring-security-oauth2-client, which is also on the classpath
 * and does NOT have setAllowedTimePeriodDiscrepancy().
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TotpService {

    private static final SecureRandom RANDOM          = new SecureRandom();
    private static final int          BACKUP_COUNT    = 10;
    private static final int          BACKUP_CHARS    = 10;
    private static final String       BACKUP_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; // no O, 0, I, 1, L

    private final ObjectMapper objectMapper;

    @Value("${platform.product-name:HCM Platform}")
    private String issuerName;

    /** Returns the QR data URI + the raw secret so the user can copy-paste if QR fails. */
    public TotpSetup setupTotp(User user) {
        SecretGenerator generator = new DefaultSecretGenerator();
        String secret = generator.generate();

        QrData data = new QrData.Builder()
                .label(user.getEmail())
                .secret(secret)
                .issuer(issuerName)
                .algorithm(HashingAlgorithm.SHA1)
                .digits(6)
                .period(30)
                .build();

        try {
            byte[] png = new ZxingPngQrGenerator().generate(data);
            String dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(png);
            return new TotpSetup(secret, data.getUri(), dataUri);
        } catch (QrGenerationException e) {
            throw new IllegalStateException("QR generation failed", e);
        }
    }

    /**
     * Verify the 6-digit code against the stored secret.
     * Allows ±1 time period (30s) drift to tolerate clock skew.
     */
    public boolean verifyCode(String secret, String code) {
        if (secret == null || code == null) return false;
        DefaultCodeVerifier verifier = new DefaultCodeVerifier(
                new DefaultCodeGenerator(), new SystemTimeProvider());
        verifier.setAllowedTimePeriodDiscrepancy(1);
        return verifier.isValidCode(secret, code);
    }

    /**
     * Generate fresh backup codes, return the plaintext list to the user
     * (one-time view), and return the hashed list to persist on the user row.
     */
    public BackupCodesIssue generateBackupCodes() {
        List<String> plain  = new ArrayList<>();
        List<String> hashed = new ArrayList<>();
        for (int i = 0; i < BACKUP_COUNT; i++) {
            String code = randomBackupCode();
            plain.add(code);
            hashed.add(HashUtil.sha256Hex(code));
        }
        return new BackupCodesIssue(plain, serialize(hashed));
    }

    /**
     * Returns true if {@code submitted} matches one of the unused backup codes
     * stored on the user. Mutates {@code user.backupCodesJson} to consume that
     * code on success (caller must save the entity).
     */
    public boolean consumeBackupCode(User user, String submitted) {
        if (user.getBackupCodesJson() == null || submitted == null) return false;
        List<String> hashed      = deserialize(user.getBackupCodesJson());
        String       submittedHash = HashUtil.sha256Hex(submitted);
        boolean      removed     = hashed.remove(submittedHash);
        if (removed) {
            user.setBackupCodesJson(serialize(hashed));
            log.info("Backup code consumed for {} ({} remaining)", user.getEmail(), hashed.size());
        }
        return removed;
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private String randomBackupCode() {
        StringBuilder sb = new StringBuilder(BACKUP_CHARS + 1);
        for (int i = 0; i < BACKUP_CHARS; i++) {
            if (i == 5) sb.append('-');
            sb.append(BACKUP_ALPHABET.charAt(RANDOM.nextInt(BACKUP_ALPHABET.length())));
        }
        return sb.toString();
    }

    private String serialize(List<String> hashes) {
        try {
            return objectMapper.writeValueAsString(hashes);
        } catch (Exception e) {
            throw new IllegalStateException("Could not serialize backup codes", e);
        }
    }

    private List<String> deserialize(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return new ArrayList<>(objectMapper.readValue(json, new TypeReference<List<String>>() {}));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    // ── value objects ─────────────────────────────────────────────────────────

    public record TotpSetup(String secret, String otpauthUri, String qrDataUri) {}
    public record BackupCodesIssue(List<String> plainCodes, String hashedJson) {}
}