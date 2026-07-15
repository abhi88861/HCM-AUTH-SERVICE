package hcm.auth.commons;

import hcm.auth.audit.LoginAttemptService;
import hcm.auth.dto.response.AuthResponse;
import hcm.auth.entity.RefreshToken;
import hcm.auth.entity.User;
import hcm.auth.exception.InvalidTokenException;
import hcm.auth.repository.RefreshTokenRepository;
import hcm.auth.security.JwtTokenProvider;
import hcm.auth.security.RefreshCookieService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TokenService {

    private final JwtTokenProvider       jwtTokenProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshCookieService   cookieService;

    /**
     * Build the AuthResponse, persist the hashed refresh token, AND set the
     * httpOnly refresh cookie on the response. Capture UA/IP for the
     * Sessions UI.
     */
    @Transactional
    public AuthResponse buildAuthResponse(User user, HttpServletRequest request, HttpServletResponse response) {

        String accessToken     = jwtTokenProvider.generateAccessToken(user);
        String rawRefreshToken = jwtTokenProvider.generateRefreshToken();

        RefreshToken stored = RefreshToken.builder()
                .userId(user.getId())
                .user(user)
                .tokenHash(HashUtil.sha256Hex(rawRefreshToken))
                .expiresAt(LocalDateTime.now().plusSeconds(
                        jwtTokenProvider.getRefreshTokenExpiryMs() / 1000))
                .revoked(false)
                .userAgent(truncate(request != null ? request.getHeader("User-Agent") : null, 500))
                .ipAddress(LoginAttemptService.extractIp(request))
                .lastUsedAt(LocalDateTime.now())
                .build();
        refreshTokenRepository.save(stored);

        // Cookie carries the secret. Body no longer includes refreshToken.
        if (response != null) cookieService.issue(response, rawRefreshToken);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(jwtTokenProvider.getAccessTokenExpiryMs())
                .user(buildUserInfo(user))
                .build();
    }

    public AuthResponse.UserInfo buildUserInfo(User user) {
        // Spec §7 JWT payload: roles as uppercase codes ("HR_MANAGER"),
        // permissions as MODULE.ACTION ("EMPLOYEE.VIEW"). The Permission
        // entity exposes getCode() = module_code + "." + action_code.
        List<String> roles = user.getRoles().stream()
                .map(r -> r.getCode())
                .collect(Collectors.toList());
        List<String> permissions = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .map(p -> p.getCode())
                .distinct()
                .collect(Collectors.toList());

        // Spec §14: force reset on first login OR when the tenant policy has
        // aged the current password past its expiry timestamp.
        boolean resetRequired =
                Boolean.TRUE.equals(user.getIsFirstLogin())
                || (user.getPasswordExpiresAt() != null
                        && user.getPasswordExpiresAt().isBefore(LocalDateTime.now()));

        return AuthResponse.UserInfo.builder()
                .id(user.getUuid())
                .tenantId(user.getTenantUuid())
                .tenantName(user.getTenantName())
                .tenantSchema(user.getTenant() != null ? user.getTenant().getSchemaName() : null)
                .email(user.getEmail())
                .fullName(user.getFullName())
                .side(user.getSide().name())
                .roles(roles)
                .permissions(permissions)
                .mfaEnabled(user.isMfaEnabled())
                .passwordResetRequired(resetRequired)
                .build();
    }

    /**
     * Reads the refresh token from the request cookie, rotates it, and sets
     * a new cookie + returns the new access token.
     */
    @Transactional
    public AuthResponse refreshToken(HttpServletRequest request, HttpServletResponse response) {
        String rawToken = cookieService.read(request);
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidTokenException("No refresh token present. Please sign in again.");
        }

        String tokenHash = HashUtil.sha256Hex(rawToken);
        RefreshToken token = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new InvalidTokenException("Refresh token not found"));

        // Reuse detection: replaying a revoked token = compromise. Burn the family.
        if (token.isRevoked()) {
            refreshTokenRepository.revokeAllByUserId(token.getUser().getId());
            cookieService.clear(response);
            log.warn("Refresh token reuse detected for user {} — all tokens revoked",
                    token.getUser().getEmail());
            throw new InvalidTokenException("Refresh token revoked. Please login again.");
        }
        if (token.isExpired()) {
            cookieService.clear(response);
            throw new InvalidTokenException("Refresh token expired. Please login again.");
        }

        // Rotate.
        token.setRevoked(true);
        token.setLastUsedAt(LocalDateTime.now());
        refreshTokenRepository.save(token);

        return buildAuthResponse(token.getUser(), request, response);
    }

    /** Revoke whatever's in the request cookie and clear it. */
    @Transactional
    public void revokeRefreshToken(HttpServletRequest request, HttpServletResponse response) {
        String rawToken = cookieService.read(request);
        if (rawToken != null) {
            String hash = HashUtil.sha256Hex(rawToken);
            refreshTokenRepository.findByTokenHash(hash).ifPresent(token -> {
                token.setRevoked(true);
                refreshTokenRepository.save(token);
            });
        }
        cookieService.clear(response);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
