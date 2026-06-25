package hcm.auth.controller;

import hcm.auth.dto.request.*;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.AuthResponse;
import hcm.auth.service.PlatformAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Platform side — Super Admin and Product Managers (your company).
 * Base URL: /api/auth/platform
 *
 * Login flow:
 *   POST /login       email + password
 *   POST /mfa/verify  email + OTP   (only if user has MFA enabled)
 */
@RestController
@RequestMapping("/api/auth/platform")
@RequiredArgsConstructor
public class PlatformAuthController {

    private final PlatformAuthService platformAuthService;

    @PostMapping("/setup")
    public ResponseEntity<ApiResponse<Void>> setupSuperAdmin(
            @Valid @RequestBody SuperAdminSetupRequest request) {

        platformAuthService.setupSuperAdmin(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(
                        "Super Admin created. Login at /api/auth/platform/login"));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            jakarta.servlet.http.HttpServletRequest  httpReq,
            jakarta.servlet.http.HttpServletResponse httpResp) {

        AuthResponse response = platformAuthService.login(request, httpReq, httpResp);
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

        AuthResponse response = platformAuthService.verifyMfa(request, httpReq, httpResp);
        return ResponseEntity.ok(ApiResponse.success("Login successful", response));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(
            jakarta.servlet.http.HttpServletRequest  httpReq,
            jakarta.servlet.http.HttpServletResponse httpResp) {
        AuthResponse response = platformAuthService.refreshToken(httpReq, httpResp);
        return ResponseEntity.ok(ApiResponse.success("Token refreshed", response));
    }

    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Void>> logout(
            jakarta.servlet.http.HttpServletRequest  httpReq,
            jakarta.servlet.http.HttpServletResponse httpResp) {
        platformAuthService.logout(httpReq, httpResp);
        return ResponseEntity.ok(ApiResponse.success("Logged out successfully"));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','ROLE_PRODUCT_MANAGER')")
    public ResponseEntity<ApiResponse<AuthResponse.UserInfo>> me(
            Authentication authentication) {

        AuthResponse.UserInfo userInfo = platformAuthService.getCurrentUser(authentication);
        return ResponseEntity.ok(ApiResponse.success("User info retrieved", userInfo));
    }
}
