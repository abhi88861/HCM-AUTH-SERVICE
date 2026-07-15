package hcm.auth.serviceImpl;

import hcm.auth.audit.LoginAttempt;
import hcm.auth.audit.LoginAttemptService;
import hcm.auth.commons.OtpService;
import hcm.auth.commons.TokenService;
import hcm.auth.dto.request.*;
import hcm.auth.dto.response.AuthResponse;
import hcm.auth.dto.response.TenantRegistrationResponse;
import hcm.auth.entity.OtpToken;
import hcm.auth.entity.Permission;
import hcm.auth.entity.Role;
import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.event.TenantCreatedEvent;
import hcm.auth.exception.*;
import hcm.auth.repository.PermissionRepository;
import hcm.auth.repository.RoleRepository;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.security.mfa.TotpService;
import hcm.auth.service.TenantAuthService;
import hcm.auth.tenancy.AuthTenantProvisioner;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Tenant-side authentication service — SRS §14 (auth) + §10 (tenant registration).
 *
 * <p><b>Registration:</b> new tenants normally arrive via billing-service — its
 * {@code POST /api/v1/billing/tenants/register} creates the Razorpay customer,
 * captures payment, and publishes {@code TENANT_CREATED}. Auth-service's
 * {@link hcm.auth.event.AuthKafkaConsumers} then invokes
 * {@link #completeTenantRegistrationFromEvent} to provision the auth schema and
 * create the tenant-admin user.</p>
 *
 * <p>{@link #registerTenant} is retained for the super-admin portal path where
 * payment happens out-of-band (wire transfer / manual). It no longer touches
 * Razorpay — that concern lives entirely in billing-service (SRS §26).</p>
 *
 * <p><b>Login / MFA / logout:</b> mirrors {@link PlatformAuthServiceImpl} but
 * scoped to {@link User.UserSide#TENANT} users (see
 * {@link UserRepository#findTenantUserByEmail}). Common lock-out, MFA, and
 * refresh-token behaviours are identical to the platform side.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TenantAuthServiceImpl implements TenantAuthService {

    // Spec §2: N and lockout duration come from tenant Company Settings.
    // These @Value fallbacks apply when Company Settings hasn't been configured
    // yet (defaults per spec §2: 5 attempts, 15-minute lockout).
    @Value("${hcm.auth.max-failed-logins:5}")
    private int maxFailedLogins;

    @Value("${hcm.auth.lock-minutes:15}")
    private int lockMinutes;

    private static final String GENERIC_AUTH_ERR  = "Invalid email or password";

    private final TenantRepository          tenantRepository;
    private final UserRepository            userRepository;
    private final RoleRepository            roleRepository;
    private final PermissionRepository      permissionRepository;
    private final PasswordEncoder           passwordEncoder;
    private final AuthTenantProvisioner     tenantProvisioner;
    private final ApplicationEventPublisher eventPublisher;
    private final OtpService                otpService;
    private final TokenService              tokenService;
    private final LoginAttemptService       loginAttemptService;
    private final TotpService               totpService;
    private final hcm.auth.security.TokenVersionStore tokenVersionStore;

    @Value("${platform.trial-days:45}")
    private int defaultTrialDays;

    // ═══════════════════════════════════════════════════════════════════════
    // Registration
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Admin-triggered tenant creation (super-admin portal path). For the normal
     * customer signup path, see billing-service + {@link #completeTenantRegistrationFromEvent}.
     */
    @Override
    @Transactional
    public TenantRegistrationResponse registerTenant(TenantRegisterRequest request) {
        validate(request);

        String slug = normalizeSlug(request.getSubdomain());
        if (tenantRepository.existsBySlug(slug)) {
            throw new DuplicateResourceException("Tenant slug already taken: " + slug);
        }
        if (userRepository.existsByEmail(request.getAdminEmail())) {
            throw new DuplicateResourceException("Admin email already in use: " + request.getAdminEmail());
        }

        // 1. Persist tenant identity — no Razorpay fields (SRS §26 clean split).
        String planCode = request.getPlan() != null ? request.getPlan().name() : Tenant.SubscriptionPlan.TRIAL.name();
        Tenant tenant = Tenant.builder()
                .slug(slug)
                .subdomain(slug)
                .name(request.getOrgName())
                .email(request.getAdminEmail())
                .schemaName("company_" + slug)
                .plan(Tenant.SubscriptionPlan.valueOf(planCode))
                .tenantStatus(Tenant.TenantStatus.TRIAL)
                .country(request.getCountry())
                .timezone(request.getTimezone())
                .industry(request.getIndustry())
                .trialEndsAt(LocalDateTime.now().plusDays(defaultTrialDays))
                .build();
        tenant = tenantRepository.save(tenant);

        // 2. Provision the auth schema (idempotent).
        tenantProvisioner.ensureProvisioned(tenant.getSchemaName());

        // 3. Create the tenant-admin user with the caller-supplied password.
        User admin = createTenantAdminUser(tenant, request);

        // 4. Fire the local Spring event — KafkaTenantEventPublisher forwards to
        //    the tenant.lifecycle.v1 topic so sibling services provision schemas.
        eventPublisher.publishEvent(TenantCreatedEvent.builder()
                .tenant(tenant)
                .adminEmail(admin.getEmail())
                .adminUserId(admin.getId())
                .build());

        log.info("Tenant registered (admin-triggered path): slug={}, plan={}, admin={}",
                slug, tenant.getPlan(), admin.getEmail());

        return TenantRegistrationResponse.builder()
                .tenantId(tenant.getId())
                .orgName(tenant.getName())
                .slug(slug)
                .subdomain(tenant.getSubdomain())
                .brandedUrl("https://" + tenant.getSubdomain() + ".hcmplatform.com")
                .schemaName(tenant.getSchemaName())
                .adminUserId(admin.getId())
                .adminEmail(admin.getEmail())
                .plan(tenant.getPlan().name())
                .tenantStatus(tenant.getTenantStatus().name())
                .maxEmployees(tenant.getMaxEmployees() == null ? 0 : tenant.getMaxEmployees())
                .rolesAssigned(List.of("TENANT_ADMIN"))
                .trialEndsAt(tenant.getTrialEndsAt())
                .message("Tenant created successfully. Please check " + admin.getEmail() + " for login instructions.")
                .build();
    }

    /**
     * Called by {@link hcm.auth.event.AuthKafkaConsumers} on receipt of
     * {@code TENANT_CREATED} from billing-service. Idempotent — safe on Kafka redelivery.
     */
    @Transactional
    public void completeTenantRegistrationFromEvent(
            UUID   tenantUuid,
            String schemaName,
            String slug,
            String companyName,
            String adminEmail,
            String plan) {

        // Idempotent guard — if we've already provisioned this tenant, no-op.
        if (slug != null && tenantRepository.findBySlug(slug).isPresent()) {
            log.debug("Tenant {} already provisioned in auth — ignoring redelivered TENANT_CREATED", slug);
            return;
        }

        String planCode = plan == null || plan.isBlank() ? "TRIAL" : plan;

        Tenant tenant = Tenant.builder()
                .slug(slug)
                .subdomain(slug)
                .name(companyName)
                .email(adminEmail)
                .schemaName(schemaName)
                .plan(Tenant.SubscriptionPlan.valueOf(planCode))
                .tenantStatus(Tenant.TenantStatus.TRIAL)
                .build();
        // Preserve billing-service's tenant UUID so cross-service FKs align.
        if (tenantUuid != null) {
            tenant.setId(tenantUuid);
        }
        tenant = tenantRepository.save(tenant);

        tenantProvisioner.ensureProvisioned(schemaName);

        // Per SRS §6, no default roles are seeded via Flyway. Provision the
        // TENANT_ADMIN role fresh, granting it every currently-configured
        // platform permission (see provisionTenantAdminRole).
        Role tenantAdminRole = provisionTenantAdminRole(tenant);

        // Admin user with a temporary password + is_first_login=true so the
        // welcome email's reset link (or password change on first login) is
        // required before any real access.
        String tempPassword = (slug == null ? "TENANT" : slug.toUpperCase()) + "@123";
        User admin = User.builder()
                .tenantFk(tenant.getId())
                .email(adminEmail)
                .passwordHash(passwordEncoder.encode(tempPassword))
                .firstName("Tenant")
                .lastName("Admin")
                .userStatus(User.UserStatus.ACTIVE)
                .side(User.UserSide.TENANT)
                .isFirstLogin(true)
                .passwordChangedAt(LocalDateTime.now())
                .build();
        Set<Role> roles = new HashSet<>();
        roles.add(tenantAdminRole);
        admin.setRoles(roles);
        userRepository.save(admin);

        log.info("Tenant completed from event: slug={}, plan={}, admin={}",
                slug, tenant.getPlan(), adminEmail);
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Login / MFA / Refresh / Logout / Me
    // ═══════════════════════════════════════════════════════════════════════

    @Override
    @Transactional
    public AuthResponse login(LoginRequest request, HttpServletRequest httpReq, HttpServletResponse httpResp) {

        User user = userRepository.findTenantUserByEmail(request.getEmail()).orElse(null);
        if (user == null) {
            loginAttemptService.record(request.getEmail(), User.UserSide.TENANT, null,
                    false, LoginAttempt.FailureReason.NO_SUCH_USER, httpReq);
            throw new BadRequestException(GENERIC_AUTH_ERR);
        }

        try {
            ensureLoginAllowed(user);
        } catch (RuntimeException ex) {
            loginAttemptService.record(request.getEmail(), User.UserSide.TENANT, user,
                    false, LoginAttempt.FailureReason.ACCOUNT_LOCKED, httpReq);
            throw ex;
        }

        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            handleFailedLogin(user);
            loginAttemptService.record(request.getEmail(), User.UserSide.TENANT, user,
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
            loginAttemptService.record(request.getEmail(), User.UserSide.TENANT, user,
                    false, LoginAttempt.FailureReason.MFA_REQUIRED, httpReq);
            return AuthResponse.builder()
                    .mfaRequired(true)
                    .user(tokenService.buildUserInfo(user))
                    .build();
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        loginAttemptService.record(request.getEmail(), User.UserSide.TENANT, user,
                true, LoginAttempt.FailureReason.OK, httpReq);
        return tokenService.buildAuthResponse(user, httpReq, httpResp);
    }

    @Override
    @Transactional
    public AuthResponse verifyMfa(MfaVerifyRequest request, HttpServletRequest httpReq, HttpServletResponse httpResp) {

        User user = userRepository.findTenantUserByEmail(request.getEmail())
                .orElseThrow(() -> new BadRequestException(GENERIC_AUTH_ERR));

        ensureLoginAllowed(user);
        try {
            if (user.getMfaMethod() == User.MfaMethod.TOTP) {
                boolean ok = totpService.verifyCode(user.getMfaSecret(), request.getOtp())
                          || totpService.consumeBackupCode(user, request.getOtp());
                if (!ok) {
                    throw new InvalidOtpException("Incorrect code. Please try again.");
                }
                userRepository.save(user);
            } else {
                otpService.verifyOtp(user, request.getOtp(), OtpToken.OtpPurpose.MFA);
            }
        } catch (RuntimeException ex) {
            loginAttemptService.record(request.getEmail(), User.UserSide.TENANT, user,
                    false, LoginAttempt.FailureReason.MFA_BAD_CODE, httpReq);
            throw ex;
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        loginAttemptService.record(request.getEmail(), User.UserSide.TENANT, user,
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

    // ═══════════════════════════════════════════════════════════════════════
    // Forgot-password / Reset (SRS §3)
    // ═══════════════════════════════════════════════════════════════════════

    @Override
    @Transactional
    public void sendPasswordResetOtp(String email) {
        // Silent no-op if the account doesn't exist — do not reveal existence.
        Optional<User> maybeUser = userRepository.findTenantUserByEmail(email);
        if (maybeUser.isEmpty()) {
            log.debug("Password-reset OTP requested for unknown tenant email: {}", email);
            return;
        }
        otpService.generateAndSendOtp(maybeUser.get(), OtpToken.OtpPurpose.RESET_PASSWORD);
        log.info("Password-reset OTP sent to {}", email);
    }

    @Override
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new ValidationException("New password and confirmation do not match");
        }

        User user = userRepository.findTenantUserByEmail(request.getEmail())
                .orElseThrow(() -> new BadRequestException("Invalid OTP or email"));

        otpService.verifyOtp(user, request.getOtp(), OtpToken.OtpPurpose.RESET_PASSWORD);

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordChangedAt(LocalDateTime.now());
        user.setIsFirstLogin(false);
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        // Invalidate every existing session for this user — force re-login with the new password.
        long newVersion = user.getTokenVersion() + 1;
        user.setTokenVersion(newVersion);
        userRepository.save(user);
        tokenVersionStore.publish(user.getUuid(), newVersion);

        log.info("Password reset successful for tenant user {}", request.getEmail());
    }

    // ═══════════════════════════════════════════════════════════════════════
    // Helpers
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Provisions the tenant's {@code TENANT_ADMIN} role, granting it every
     * permission currently configured by the super admin at the platform level.
     * If the role already exists (idempotent Kafka redelivery), returns it as-is.
     *
     * <p>Per SRS §6, no roles or permissions are seeded via Flyway. The super
     * admin populates the master permission catalog through
     * {@code POST /api/auth/platform/rbac/permissions} before any tenants
     * register. This method reads that catalog at provisioning time — so
     * TENANT_ADMIN always gets everything the platform currently offers.</p>
     */
    private Role provisionTenantAdminRole(Tenant tenant) {
        return roleRepository
                .findByCodeAndTenantFk("TENANT_ADMIN", tenant.getId())
                .orElseGet(() -> {
                    Set<Permission> allPerms = new HashSet<>(permissionRepository.findAll());
                    Role role = Role.builder()
                            .code("TENANT_ADMIN")
                            .name("Tenant Admin")
                            .description("Full administrative control within this tenant")
                            .system(true)
                            .tenantFk(tenant.getId())
                            .permissions(allPerms)
                            .build();
                    Role saved = roleRepository.save(role);
                    log.info("Provisioned TENANT_ADMIN role for tenant {} with {} permission(s)",
                            tenant.getSlug(), allPerms.size());
                    if (allPerms.isEmpty()) {
                        // Not fatal — the tenant admin can be assigned permissions
                        // later — but it's a smell worth surfacing to ops.
                        log.warn("No platform permissions configured yet — TENANT_ADMIN " +
                                "for tenant {} has NO permissions. Super admin must configure " +
                                "the permission catalog via /api/auth/platform/rbac/permissions.",
                                tenant.getSlug());
                    }
                    return saved;
                });
    }

    private User createTenantAdminUser(Tenant tenant, TenantRegisterRequest req) {
        String password = req.getAdminPassword() != null && !req.getAdminPassword().isBlank()
                ? req.getAdminPassword()
                : tenant.getSlug().toUpperCase() + "@123";

        Role adminRole = provisionTenantAdminRole(tenant);

        User admin = User.builder()
                .tenantFk(tenant.getId())
                .email(req.getAdminEmail())
                .passwordHash(passwordEncoder.encode(password))
                .firstName(safe(req.getAdminFirstName(), "Tenant"))
                .lastName(safe(req.getAdminLastName(), "Admin"))
                .phone(req.getAdminPhone())
                .userStatus(User.UserStatus.ACTIVE)
                .side(User.UserSide.TENANT)
                // If the admin provided their own password we treat first-login as complete;
                // otherwise force a reset on the temporary "SLUG@123" default.
                .isFirstLogin(req.getAdminPassword() == null || req.getAdminPassword().isBlank())
                .passwordChangedAt(LocalDateTime.now())
                .build();

        Set<Role> roles = new HashSet<>();
        roles.add(adminRole);
        admin.setRoles(roles);
        return userRepository.save(admin);
    }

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
            log.warn("Tenant account temporarily locked: {} ({} failed attempts)",
                    user.getEmail(), attempts);
        }
        userRepository.save(user);
    }

    private void validate(TenantRegisterRequest req) {
        if (req.getSubdomain() == null || req.getSubdomain().isBlank())
            throw new ValidationException("Subdomain is required");
        if (req.getOrgName() == null || req.getOrgName().isBlank())
            throw new ValidationException("Organization name is required");
        if (req.getAdminEmail() == null || req.getAdminEmail().isBlank())
            throw new ValidationException("Admin email is required");
    }

    private static String normalizeSlug(String s) {
        return s.trim().toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    private static String safe(String s, String fallback) {
        return (s == null || s.isBlank()) ? fallback : s;
    }
}
