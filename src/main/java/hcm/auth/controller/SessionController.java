package hcm.auth.controller;

import hcm.auth.commons.HashUtil;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.SessionResponse;
import hcm.auth.entity.RefreshToken;
import hcm.auth.entity.User;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.RefreshTokenRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.security.RefreshCookieService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lets a signed-in user see and revoke their own active sessions.
 * "Current" is now exact: the row whose tokenHash matches the refresh cookie
 * that came in with the request.
 */
@RestController
@RequestMapping("/api/auth/tenant/sessions")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class SessionController {

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository         userRepository;
    private final RefreshCookieService   cookieService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<SessionResponse>>> list(
            Authentication auth, HttpServletRequest request) {

        User user = currentUser(auth);
        String currentHash = currentTokenHash(request);
        List<RefreshToken> active = refreshTokenRepository.findActiveByUserId(user.getId());

        List<SessionResponse> resp = active.stream().map((t) -> SessionResponse.builder()
                .id(t.getUuid())
                .createdAt(t.getCreatedAt())
                .expiresAt(t.getExpiresAt())
                .lastUsedAt(t.getLastUsedAt())
                .userAgent(t.getUserAgent())
                .ipAddress(t.getIpAddress())
                .current(currentHash != null && currentHash.equals(t.getTokenHash()))
                .build()).toList();

        return ResponseEntity.ok(ApiResponse.success("Sessions fetched", resp));
    }

    @DeleteMapping("/{sessionId}")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> revoke(
            @PathVariable UUID sessionId, Authentication auth) {

        User user = currentUser(auth);
        RefreshToken token = refreshTokenRepository
                .findByIdAndUser_Id(sessionId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Session not found"));
        token.setRevoked(true);
        refreshTokenRepository.save(token);
        return ResponseEntity.ok(ApiResponse.success("Session revoked"));
    }

    @PostMapping("/revoke-others")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Integer>>> revokeOthers(
            Authentication auth, HttpServletRequest request) {

        User user = currentUser(auth);
        String currentHash = currentTokenHash(request);

        List<RefreshToken> active = refreshTokenRepository.findActiveByUserId(user.getId());
        if (active.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("No other sessions", Map.of("revoked", 0)));
        }

        // Pick the row to KEEP: the one whose hash matches the cookie. Fall back
        // to the most recent if no cookie was sent (e.g. dev tool curl).
        UUID keepId = active.stream()
                .filter(t -> currentHash != null && currentHash.equals(t.getTokenHash()))
                .map(RefreshToken::getId)
                .findFirst()
                .orElse(active.get(0).getId());

        int revoked = refreshTokenRepository.revokeAllByUserIdExcept(user.getId(), keepId);
        return ResponseEntity.ok(ApiResponse.success(
                "Other sessions revoked", Map.of("revoked", revoked)));
    }

    private String currentTokenHash(HttpServletRequest request) {
        String raw = cookieService.read(request);
        return raw == null ? null : HashUtil.sha256Hex(raw);
    }

    private User currentUser(Authentication authentication) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
