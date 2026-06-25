package hcm.auth.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * The refresh token now lives in an httpOnly cookie, not in the JSON body.
 *
 *   Set-Cookie: refresh_token=...; HttpOnly; Secure; SameSite=Lax; Path=/api/auth; Max-Age=...
 *
 * Frontend just calls /api/auth/.../refresh with withCredentials:true and the
 * browser ships the cookie automatically. Nothing in JS ever sees the token.
 */
@Component
public class RefreshCookieService {

    public static final String COOKIE_NAME = "hcm_refresh";

    @Value("${jwt.refresh-token-expiry-ms:604800000}")
    private long refreshTokenExpiryMs;

    /** Dev: false (HTTP localhost). Prod: must be true. */
    @Value("${security.cookie.secure:false}")
    private boolean cookieSecure;

    /** Scope the cookie to the auth API so other services don't see it. */
    @Value("${security.cookie.path:/api/auth}")
    private String cookiePath;

    /** SameSite — Lax is safest default; Strict if you don't need cross-site flows. */
    @Value("${security.cookie.same-site:Lax}")
    private String sameSite;

    public void issue(HttpServletResponse response, String refreshTokenValue) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, refreshTokenValue)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(sameSite)
                .path(cookiePath)
                .maxAge(Duration.ofMillis(refreshTokenExpiryMs))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void clear(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(sameSite)
                .path(cookiePath)
                .maxAge(Duration.ZERO)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public String read(HttpServletRequest request) {
        if (request == null || request.getCookies() == null) return null;
        for (var c : request.getCookies()) {
            if (COOKIE_NAME.equals(c.getName())) return c.getValue();
        }
        return null;
    }
}
