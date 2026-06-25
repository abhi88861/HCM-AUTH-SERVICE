package hcm.auth.controller;

import hcm.auth.dto.request.*;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.AuthResponse;
import hcm.auth.dto.response.TenantRegistrationResponse;
import hcm.auth.service.TenantAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Tenant side — customer companies + their employees.
 * Base URL: /api/auth/tenant
 *
 * Register flow:
 *   POST /register      org details + admin email + password → tenant + ORG_ADMIN user
 *
 * Login flow:
 *   POST /login         email + password
 *   POST /mfa/verify    email + OTP   (only if user has MFA enabled)
 *
 * Forgot password:
 *   POST /forgot-password   email
 *   POST /reset-password    email + OTP + newPassword + confirmPassword
 */
@RestController
@RequestMapping("/api/auth/tenant")
@RequiredArgsConstructor
public class TenantAuthController {

    private final TenantAuthService tenantAuthService;

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<TenantRegistrationResponse>> register(
            @Valid @RequestBody TenantRegisterRequest request) {

        TenantRegistrationResponse response = tenantAuthService.registerTenant(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(response.getMessage(), response));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            jakarta.servlet.http.HttpServletRequest  httpReq,
            jakarta.servlet.http.HttpServletResponse httpResp) {

        AuthResponse response = tenantAuthService.login(request, httpReq, httpResp);
        String msg = response.isMfaRequired()
                ? "MFA OTP sent. Submit it at /mfa/verify to complete login."
                : "Login successful";
        return ResponseEntity.ok(ApiResponse.success(msg, response));
    }

    @PostMapping("/mfa/verify")
    public ResponseEntity<ApiResponse<AuthResponse>> verifyMfa(
            @Valid @RequestBody MfaVerifyRequest request,
            jakarta.servlet.http.HttpServletRequest  httpReq,
            jakarta.servlet.http.HttpServletResponse httpResp) {

        AuthResponse response = tenantAuthService.verifyMfa(request, httpReq, httpResp);
        return ResponseEntity.ok(ApiResponse.success("Login successful", response));
    }

    /** Refresh reads the refresh token from the httpOnly cookie — no body needed. */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(
            jakarta.servlet.http.HttpServletRequest  httpReq,
            jakarta.servlet.http.HttpServletResponse httpResp) {
        AuthResponse response = tenantAuthService.refreshToken(httpReq, httpResp);
        return ResponseEntity.ok(ApiResponse.success("Token refreshed", response));
    }

    /** Logout clears the cookie and revokes the matching token. */
    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Void>> logout(
            jakarta.servlet.http.HttpServletRequest  httpReq,
            jakarta.servlet.http.HttpServletResponse httpResp) {
        tenantAuthService.logout(httpReq, httpResp);
        return ResponseEntity.ok(ApiResponse.success("Logged out successfully"));
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> me(
            Authentication authentication) {

        AuthResponse.UserInfo userInfo = tenantAuthService.getCurrentUser(authentication);
        return ResponseEntity.ok(ApiResponse.success("User info retrieved", userInfo));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {

        tenantAuthService.sendPasswordResetOtp(request.getEmail());
        return ResponseEntity.ok(ApiResponse.success(
                "If an account exists with this email, a reset OTP has been sent."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<Void>> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {

        tenantAuthService.resetPassword(request);
        return ResponseEntity.ok(ApiResponse.success(
                "Password reset successful. You can now log in with your new password."));
    }
}
