package hcm.auth.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Guards all /api/auth/internal/** endpoints with a shared secret header.
 *
 * Why this is needed:
 *   Internal endpoints are mapped under /api/auth/** which is publicly routable
 *   through the gateway. @PreAuthorize(RBAC) alone is not enough — a malicious
 *   tenant user with the right role could call these endpoints directly.
 *   This filter adds a network-layer secret that only sibling services know,
 *   so the check happens BEFORE Spring Security's RBAC even runs.
 *
 * How it works:
 *   1. Every Feign call from a sibling service includes the header:
 *        X-Internal-Secret: <value of internal.secret property>
 *   2. This filter intercepts all /api/auth/internal/** paths.
 *   3. It compares the header value using a constant-time digest comparison
 *      to prevent timing attacks.
 *   4. Missing or wrong secret → 403 immediately, before any JWT processing.
 *
 * The secret must be identical in:
 *   - hcm-auth-service  application.properties: internal.secret=...
 *   - hcm-employee-service FeignInternalInterceptor (reads same env var)
 *   Both services read it from INTERNAL_SECRET environment variable.
 */
@Component
@Slf4j
public class InternalRequestFilter extends OncePerRequestFilter {

    private static final String INTERNAL_PATH_PREFIX = "/api/auth/internal";
    private static final String SECRET_HEADER        = "X-Internal-Secret";

    private final byte[] expectedSecretBytes;

    public InternalRequestFilter(
            @Value("${internal.secret}") String secret) {

        if (!StringUtils.hasText(secret) || secret.length() < 32) {
            throw new IllegalStateException(
                    "internal.secret must be set and at least 32 characters. " +
                    "Generate with: openssl rand -hex 32");
        }
        this.expectedSecretBytes = secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Only intercept internal paths — all other paths pass through untouched
        return !request.getRequestURI().startsWith(INTERNAL_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String providedSecret = request.getHeader(SECRET_HEADER);

        if (!constantTimeEquals(providedSecret, expectedSecretBytes)) {
            log.warn("Rejected internal request to {} — missing or invalid {}. IP: {}",
                    request.getRequestURI(), SECRET_HEADER, request.getRemoteAddr());
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"error\":\"Forbidden\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Constant-time comparison to prevent timing attacks.
     * We hash both sides with SHA-256 so the comparison always
     * operates on equal-length arrays regardless of input length.
     */
    private boolean constantTimeEquals(String provided, byte[] expectedBytes) {
        if (!StringUtils.hasText(provided)) return false;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] providedHash = md.digest(provided.getBytes(StandardCharsets.UTF_8));
            byte[] expectedHash = md.digest(expectedBytes);
            return MessageDigest.isEqual(providedHash, expectedHash);
        } catch (Exception e) {
            return false;
        }
    }
}