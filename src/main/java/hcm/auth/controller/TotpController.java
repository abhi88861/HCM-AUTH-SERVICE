package hcm.auth.controller;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.entity.User;
import hcm.auth.exception.BadRequestException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.RefreshTokenRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.security.mfa.TotpService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Authenticator-app MFA management (separate from email-OTP MFA on /me/mfa/*).
 *
 *   POST /api/auth/me/totp/setup     → returns QR data URI + secret (one-time)
 *   POST /api/auth/me/totp/confirm   → user submits a 6-digit code to activate
 *   POST /api/auth/me/totp/disable   → require current TOTP code to disarm
 *   POST /api/auth/me/totp/backup-codes/regenerate
 *                                    → wipes the old list, returns 10 new codes
 */
@RestController
@RequestMapping("/api/auth/me/totp")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class TotpController {

    private final UserRepository         userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TotpService            totpService;
    private final AuditService           auditService;

    @PostMapping("/setup")
    @Transactional
    public ResponseEntity<ApiResponse<TotpSetupResponse>> setup(Authentication auth) {
        User user = currentUser(auth);
        if (user.isMfaEnabled() && user.getMfaMethod() == User.MfaMethod.TOTP) {
            throw new BadRequestException("TOTP is already enabled. Disable it first to set up again.");
        }
        TotpService.TotpSetup setup = totpService.setupTotp(user);
        user.setMfaSecret(setup.secret());
        user.setMfaSetupPending(true);
        userRepository.save(user);

        return ResponseEntity.ok(ApiResponse.success(
                "Scan the QR or enter the secret in your authenticator app, then confirm.",
                new TotpSetupResponse(setup.secret(), setup.otpauthUri(), setup.qrDataUri())));
    }

    @PostMapping("/confirm")
    @Transactional
    public ResponseEntity<ApiResponse<BackupCodesResponse>> confirm(
            @Valid @RequestBody CodeRequest body, Authentication auth) {

        User user = currentUser(auth);
        if (!user.isMfaSetupPending() || user.getMfaSecret() == null) {
            throw new BadRequestException("No TOTP setup in progress. Start with /setup.");
        }
        if (!totpService.verifyCode(user.getMfaSecret(), body.getCode())) {
            throw new BadRequestException("Incorrect code. Try again.");
        }

        TotpService.BackupCodesIssue codes = totpService.generateBackupCodes();
        user.setMfaEnabled(true);
        user.setMfaMethod(User.MfaMethod.TOTP);
        user.setMfaSetupPending(false);
        user.setBackupCodesJson(codes.hashedJson());

        auditService.log(AuditAction.MFA_ENABLED, user, Map.of("method", "TOTP"));
        log.info("TOTP enabled for {}", user.getEmail());

        return ResponseEntity.ok(ApiResponse.success(
                "TOTP enabled. Save these backup codes — each works once.",
                new BackupCodesResponse(codes.plainCodes())));
    }

    @PostMapping("/disable")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> disable(
            @Valid @RequestBody CodeRequest body, Authentication auth) {

        User user = currentUser(auth);
        if (user.getMfaMethod() != User.MfaMethod.TOTP) {
            throw new BadRequestException("TOTP isn't enabled.");
        }
        // Require a current code to disarm — prevents drive-by disable on a stolen session.
        boolean ok = totpService.verifyCode(user.getMfaSecret(), body.getCode())
                  || totpService.consumeBackupCode(user, body.getCode());
        if (!ok) throw new BadRequestException("Incorrect code.");

        user.setMfaEnabled(false);
        user.setMfaMethod(User.MfaMethod.EMAIL);
        user.setMfaSecret(null);
        user.setBackupCodesJson(null);
        // Defensive: blow away every refresh token in case the secret was compromised.
        refreshTokenRepository.revokeAllByUserId(user.getId());

        auditService.log(AuditAction.MFA_DISABLED, user, Map.of("method", "TOTP"));
        log.info("TOTP disabled for {} — all sessions revoked", user.getEmail());
        return ResponseEntity.ok(ApiResponse.success("TOTP disabled."));
    }

    @PostMapping("/backup-codes/regenerate")
    @Transactional
    public ResponseEntity<ApiResponse<BackupCodesResponse>> regenerateBackupCodes(
            @Valid @RequestBody CodeRequest body, Authentication auth) {

        User user = currentUser(auth);
        if (user.getMfaMethod() != User.MfaMethod.TOTP) {
            throw new BadRequestException("TOTP isn't enabled.");
        }
        if (!totpService.verifyCode(user.getMfaSecret(), body.getCode())) {
            throw new BadRequestException("Incorrect code.");
        }

        TotpService.BackupCodesIssue codes = totpService.generateBackupCodes();
        user.setBackupCodesJson(codes.hashedJson());

        auditService.log(AuditAction.MFA_ENABLED, user, Map.of("event", "backup_codes_regenerated"));
        return ResponseEntity.ok(ApiResponse.success(
                "New backup codes — your old list is invalid.",
                new BackupCodesResponse(codes.plainCodes())));
    }

    // ── DTOs ────────────────────────────────────────────────────

    @Data
    public static class CodeRequest {
        @NotBlank
        @Size(min = 6, max = 11) // 6 for TOTP, 11 for "AAAAA-AAAAA" backup
        private String code;
    }

    public record TotpSetupResponse(String secret, String otpauthUri, String qrDataUri) {}
    public record BackupCodesResponse(List<String> backupCodes) {}

    private User currentUser(Authentication authentication) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
