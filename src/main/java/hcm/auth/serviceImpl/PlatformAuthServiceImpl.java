package hcm.auth.serviceImpl;

import hcm.auth.audit.LoginAttempt;
import hcm.auth.audit.LoginAttemptService;
import hcm.auth.commons.OtpService;
import hcm.auth.commons.TokenService;
import hcm.auth.dto.request.*;
import hcm.auth.dto.response.AuthResponse;
import hcm.auth.entity.*;
import hcm.auth.exception.*;
import hcm.auth.repository.*;
import hcm.auth.service.PlatformAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlatformAuthServiceImpl implements PlatformAuthService {

    // Spec §2: 5 attempts / 15 min lockout are defaults; ops can override.
    @Value("${hcm.auth.max-failed-logins:5}")
    private int maxFailedLogins;

    @Value("${hcm.auth.lock-minutes:15}")
    private int lockMinutes;

    private static final String GENERIC_AUTH_ERR  = "Invalid email or password";

    private final UserRepository       userRepository;
    private final RoleRepository       roleRepository;
    private final OtpService           otpService;
    private final TokenService         tokenService;
    private final PasswordEncoder      passwordEncoder;
    private final LoginAttemptService  loginAttemptService;
    private final hcm.auth.security.mfa.TotpService totpService;

    @Value("${platform.setup-key}")
    private String setupKey;

    @Override
    @Transactional
    public void setupSuperAdmin(SuperAdminSetupRequest request) {

        if (!constantTimeEquals(setupKey, request.getSetupKey())) {
            throw new InvalidSetupKeyException("Invalid setup key");
        }
        if (userRepository.superAdminExists()) {
            throw new DuplicateResourceException("Super Admin already exists");
        }
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new DuplicateResourceException("Email already registered");
        }

        // Per SRS §6, no default records are seeded in Flyway. If the
        // SUPER_ADMIN role hasn't been created yet by an earlier bootstrap
        // attempt, create it here. It's a platform-level role (tenantFk = null).
        Role superAdminRole = roleRepository.findByCode("SUPER_ADMIN")
                .orElseGet(() -> roleRepository.save(Role.builder()
                        .code("SUPER_ADMIN")
                        .name("Super Admin")
                        .description("Platform owner — full access to every tenant and platform-level API")
                        .system(true)
                        .tenantFk(null)
                        .build()));

        User superAdmin = User.builder()
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .side(User.UserSide.PLATFORM)
                .userStatus(User.UserStatus.ACTIVE)
                .emailVerified(true)
                .emailVerifiedAt(LocalDateTime.now())
                .passwordChangedAt(LocalDateTime.now())
                .build();
        superAdmin.getRoles().add(superAdminRole);
        userRepository.save(superAdmin);

        log.info("Super Admin created: {} (SUPER_ADMIN role: {})",
                request.getEmail(),
                superAdminRole.getId());
    }

    @Override
    @Transactional
    public AuthResponse login(LoginRequest request, HttpServletRequest httpReq, HttpServletResponse httpResp) {

        User user = userRepository.findPlatformUserByEmail(request.getEmail()).orElse(null);
        if (user == null) {
            loginAttemptService.record(request.getEmail(), User.UserSide.PLATFORM, null,
                    false, LoginAttempt.FailureReason.NO_SUCH_USER, httpReq);
            throw new BadRequestException(GENERIC_AUTH_ERR);
        }

        try {
            ensureLoginAllowed(user);
        } catch (RuntimeException ex) {
            loginAttemptService.record(request.getEmail(), User.UserSide.PLATFORM, user,
                    false, LoginAttempt.FailureReason.ACCOUNT_LOCKED, httpReq);
            throw ex;
        }

        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            handleFailedLogin(user);
            loginAttemptService.record(request.getEmail(), User.UserSide.PLATFORM, user,
                    false, LoginAttempt.FailureReason.BAD_PASSWORD, httpReq);
            throw new BadRequestException(GENERIC_AUTH_ERR);
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);

        if (user.isMfaEnabled()) {
            if (user.getMfaMethod() == User.MfaMethod.EMAIL) {
                otpService.generateAndSendOtp(user, OtpToken.OtpPurpose.MFA);
            }
            userRepository.save(user);
            loginAttemptService.record(request.getEmail(), User.UserSide.PLATFORM, user,
                    false, LoginAttempt.FailureReason.MFA_REQUIRED, httpReq);
            return AuthResponse.builder()
                    .mfaRequired(true)
                    .user(tokenService.buildUserInfo(user))
                    .build();
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        loginAttemptService.record(request.getEmail(), User.UserSide.PLATFORM, user,
                true, LoginAttempt.FailureReason.OK, httpReq);
        return tokenService.buildAuthResponse(user, httpReq, httpResp);
    }

    @Override
    @Transactional
    public AuthResponse verifyMfa(MfaVerifyRequest request, HttpServletRequest httpReq, HttpServletResponse httpResp) {

        User user = userRepository.findPlatformUserByEmail(request.getEmail())
                .orElseThrow(() -> new BadRequestException(GENERIC_AUTH_ERR));

        ensureLoginAllowed(user);
        try {
            if (user.getMfaMethod() == User.MfaMethod.TOTP) {
                boolean ok = totpService.verifyCode(user.getMfaSecret(), request.getOtp())
                          || totpService.consumeBackupCode(user, request.getOtp());
                if (!ok) {
                    throw new hcm.auth.exception.InvalidOtpException("Incorrect code. Please try again.");
                }
                userRepository.save(user);
            } else {
                otpService.verifyOtp(user, request.getOtp(), OtpToken.OtpPurpose.MFA);
            }
        } catch (RuntimeException ex) {
            loginAttemptService.record(request.getEmail(), User.UserSide.PLATFORM, user,
                    false, LoginAttempt.FailureReason.MFA_BAD_CODE, httpReq);
            throw ex;
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        loginAttemptService.record(request.getEmail(), User.UserSide.PLATFORM, user,
                true, LoginAttempt.FailureReason.OK, httpReq);
        return tokenService.buildAuthResponse(user, httpReq, httpResp);
    }

    @Override
    @Transactional
    public AuthResponse refreshToken(HttpServletRequest httpReq, HttpServletResponse httpResp) {
        return tokenService.refreshToken(httpReq, httpResp);
    }

    @Override
    @Transactional
    public void logout(HttpServletRequest httpReq, HttpServletResponse httpResp) {
        tokenService.revokeRefreshToken(httpReq, httpResp);
    }

    @Override
    public AuthResponse.UserInfo getCurrentUser(Authentication authentication) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        User user = userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return tokenService.buildUserInfo(user);
    }

    // ─── helpers ────────────────────────────────────────────────

    private void ensureLoginAllowed(User user) {
        if (user.isCurrentlyLocked()) {
            throw new AccountLockedException(
                    "Account locked until " + user.getLockedUntil() + ". Try again later.");
        }
        if (user.getUserStatus() == User.UserStatus.LOCKED) {
            throw new AccountLockedException("Account is locked. Contact support.");
        }
        if (user.getUserStatus() == User.UserStatus.INACTIVE) {
            throw new AccountInactiveException("Account is inactive. Contact support.");
        }
    }

    private void handleFailedLogin(User user) {
        int attempts = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(attempts);
        if (attempts >= maxFailedLogins) {
            user.setLockedUntil(LocalDateTime.now().plusMinutes(lockMinutes));
            log.warn("Account temporarily locked: {} ({} failed attempts)",
                    user.getEmail(), attempts);
        }
        userRepository.save(user);
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(), b.getBytes());
    }
}
