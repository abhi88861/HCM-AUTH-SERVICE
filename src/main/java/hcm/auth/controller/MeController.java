package hcm.auth.controller;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.commons.TokenService;
import hcm.auth.dto.request.UpdateProfileRequest;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.AuthResponse;
import hcm.auth.entity.User;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.RefreshTokenRepository;
import hcm.auth.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Authenticated current-user endpoints (tenant + platform — same shape).
 *
 *   GET    /api/auth/me           full UserInfo
 *   PATCH  /api/auth/me           edit first/last/phone
 *   POST   /api/auth/me/mfa/enable    flips mfaEnabled=true
 *   POST   /api/auth/me/mfa/disable   flips off + revokes other sessions (defensive)
 */
@RestController
@RequestMapping("/api/auth/me")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class MeController {

    private final UserRepository         userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TokenService           tokenService;
    private final AuditService           auditService;

    @GetMapping
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> me(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Profile", tokenService.buildUserInfo(currentUser(auth))));
    }

    @PatchMapping
    @Transactional
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> update(
            @Valid @RequestBody UpdateProfileRequest body,
            Authentication auth) {

        User user = currentUser(auth);
        if (body.getFirstName() != null) user.setFirstName(body.getFirstName());
        if (body.getLastName()  != null) user.setLastName(body.getLastName());
        if (body.getPhone()     != null) user.setPhone(body.getPhone().isBlank() ? null : body.getPhone());
        auditService.log(AuditAction.PROFILE_UPDATED, user, java.util.Map.of());
        return ResponseEntity.ok(ApiResponse.success("Profile updated", tokenService.buildUserInfo(user)));
    }

    @PostMapping("/mfa/enable")
    @Transactional
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> enableMfa(Authentication auth) {
        User user = currentUser(auth);
        if (user.isMfaEnabled()) {
            return ResponseEntity.ok(ApiResponse.success("MFA already enabled", tokenService.buildUserInfo(user)));
        }
        user.setMfaEnabled(true);
        auditService.log(AuditAction.MFA_ENABLED, user, java.util.Map.of());
        log.info("MFA enabled for {}", user.getEmail());
        return ResponseEntity.ok(ApiResponse.success("MFA enabled", tokenService.buildUserInfo(user)));
    }

    @PostMapping("/mfa/disable")
    @Transactional
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> disableMfa(Authentication auth) {
        User user = currentUser(auth);
        if (!user.isMfaEnabled()) {
            return ResponseEntity.ok(ApiResponse.success("MFA already disabled", tokenService.buildUserInfo(user)));
        }
        user.setMfaEnabled(false);
        // Defensive: invalidate all sessions so any prior MFA-bypass tokens die.
        refreshTokenRepository.revokeAllByUserId(user.getId());
        auditService.log(AuditAction.MFA_DISABLED, user, java.util.Map.of());
        log.info("MFA disabled for {} — all refresh tokens revoked", user.getEmail());
        return ResponseEntity.ok(ApiResponse.success("MFA disabled", tokenService.buildUserInfo(user)));
    }

    private User currentUser(Authentication authentication) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
