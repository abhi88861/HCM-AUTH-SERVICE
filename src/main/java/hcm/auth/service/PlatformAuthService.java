package hcm.auth.service;

import hcm.auth.dto.request.*;
import hcm.auth.dto.response.AuthResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;

public interface PlatformAuthService {

    void setupSuperAdmin(SuperAdminSetupRequest request);

    AuthResponse login(LoginRequest request, HttpServletRequest httpReq, HttpServletResponse httpResp);

    AuthResponse verifyMfa(MfaVerifyRequest request, HttpServletRequest httpReq, HttpServletResponse httpResp);

    AuthResponse refreshToken(HttpServletRequest httpReq, HttpServletResponse httpResp);

    void logout(HttpServletRequest httpReq, HttpServletResponse httpResp);

    AuthResponse.UserInfo getCurrentUser(Authentication authentication);
}
