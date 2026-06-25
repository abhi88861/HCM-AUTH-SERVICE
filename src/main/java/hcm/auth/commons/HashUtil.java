package hcm.auth.commons;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

public final class HashUtil {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final HexFormat    HEX           = HexFormat.of();

    private HashUtil() {}

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static boolean matches(String raw, String hashHex) {
        if (raw == null || hashHex == null) return false;
        byte[] expected = HEX.parseHex(hashHex);
        byte[] actual   = HEX.parseHex(sha256Hex(raw));
        return MessageDigest.isEqual(expected, actual);
    }

    // 256-bit (32-byte) cryptographically random URL-safe token
    public static String secureRandomToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
