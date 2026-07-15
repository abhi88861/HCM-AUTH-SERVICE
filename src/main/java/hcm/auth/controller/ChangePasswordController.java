package hcm.auth.controller;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.commons.TokenService;
import hcm.auth.dto.request.ChangePasswordRequest;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.AuthResponse;
import hcm.auth.entity.User;
import hcm.auth.exception.BadRequestException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.RefreshTokenRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.security.TokenVersionStore;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Backs both the mandatory first-login flow (SRS §14) and voluntary password
 * changes from the profile page. Verifies the current password with the same
 * encoder used at login, clears the first-login flag, bumps token_version so
 * every other active session for this user is revoked at the gateway
 * (see {@link TokenVersionStore}), and refreshes the {@code AuthResponse.UserInfo}
 * — the frontend uses the returned {@code passwordResetRequired=false} to lift
 * its /first-login gate.
 */
@RestController
@RequestMapping("/api/auth/change-password")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
@Slf4j
public class ChangePasswordController {

    private final UserRepository         userRepository;
    private final PasswordEncoder        passwordEncoder;
    private final TokenService           tokenService;
    private final TokenVersionStore      tokenVersionStore;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditService           auditService;

    @PostMapping
    @Transactional
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> change(
            @Valid @RequestBody ChangePasswordRequest request,
            Authentication authentication) {

        User user = currentUser(authentication);

        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw new BadRequestException("New password must differ from the current one");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordChangedAt(LocalDateTime.now());
        user.setIsFirstLogin(false);

        long newVersion = user.getTokenVersion() + 1;
        user.setTokenVersion(newVersion);
        userRepository.save(user);

        // Invalidate every other still-live session for this user. The gateway
        // rejects any JWT whose token_ver claim is stale; refresh tokens are
        // burned so the httpOnly cookie can't rotate a new access token either.
        tokenVersionStore.publish(user.getUuid(), newVersion);
        refreshTokenRepository.revokeAllByUserId(user.getId());

        auditService.log(AuditAction.PASSWORD_CHANGED, user, java.util.Map.of());
        log.info("Password changed for {}", user.getEmail());

        return ResponseEntity.ok(ApiResponse.success(
                "Password updated", tokenService.buildUserInfo(user)));
    }

    private User currentUser(Authentication authentication) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
