package hcm.auth.controller;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.commons.OtpService;
import hcm.auth.dto.request.ForgotPasswordRequest;
import hcm.auth.dto.request.VerifyEmailRequest;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.entity.OtpToken;
import hcm.auth.entity.User;
import hcm.auth.exception.BadRequestException;
import hcm.auth.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api/auth/tenant")
@RequiredArgsConstructor
@Slf4j
public class EmailVerificationController {

    private final OtpService     otpService;
    private final UserRepository userRepository;
    private final AuditService   auditService;

    /** Re-request a verification OTP (e.g. user lost the email). */
    @PostMapping("/resend-verification")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> resend(@Valid @RequestBody ForgotPasswordRequest req) {
        userRepository.findTenantUserByEmail(req.getEmail()).ifPresent(user -> {
            if (user.isEmailVerified()) return;
            otpService.generateAndSendOtp(user, OtpToken.OtpPurpose.EMAIL_VERIFICATION);
        });
        // Generic — no enumeration leak.
        return ResponseEntity.ok(ApiResponse.success(
                "If a matching unverified account exists, a verification code has been sent."));
    }

    /** Submit the 6-digit code received by email to mark the user verified. */
    @PostMapping("/verify-email")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> verify(@Valid @RequestBody VerifyEmailRequest req) {

        User user = userRepository.findTenantUserByEmail(req.getEmail())
                .orElseThrow(() -> new BadRequestException("Invalid email or code"));

        if (user.isEmailVerified()) {
            return ResponseEntity.ok(ApiResponse.success("Email already verified"));
        }

        otpService.verifyOtp(user, req.getOtp(), OtpToken.OtpPurpose.EMAIL_VERIFICATION);

        user.setEmailVerified(true);
        user.setEmailVerifiedAt(LocalDateTime.now());
        userRepository.save(user);

        auditService.log(AuditAction.EMAIL_VERIFIED, user, Map.of());
        log.info("Email verified: {}", user.getEmail());

        return ResponseEntity.ok(ApiResponse.success("Email verified. You can now sign in."));
    }
}
