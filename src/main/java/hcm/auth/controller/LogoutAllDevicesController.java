package hcm.auth.controller;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.entity.User;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.RefreshTokenRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.security.RefreshCookieService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * Revokes every refresh token for the calling user AND clears the local cookie.
 * Different intent from /sessions/revoke-others — that one keeps the current
 * device signed in. This one signs everything out, including this one.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class LogoutAllDevicesController {

    private final UserRepository         userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshCookieService   cookieService;
    private final AuditService           auditService;

    @PostMapping("/logout-all-devices")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, String>>> logoutAll(
            Authentication authentication, HttpServletResponse response) {

        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        User user = userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        refreshTokenRepository.revokeAllByUserId(user.getId());
        cookieService.clear(response);

        auditService.log(AuditAction.LOGOUT_ALL_DEVICES, user, Map.of());
        log.info("All sessions revoked for {}", user.getEmail());

        return ResponseEntity.ok(ApiResponse.success(
                "Signed out from every device", Map.of("status", "ok")));
    }
}
