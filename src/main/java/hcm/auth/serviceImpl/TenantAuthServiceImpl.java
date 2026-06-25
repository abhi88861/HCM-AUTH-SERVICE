package hcm.auth.serviceImpl;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.audit.LoginAttempt;
import hcm.auth.audit.LoginAttemptService;
import hcm.auth.billing.SubscriptionHistory;
import hcm.auth.billing.SubscriptionHistoryRepository;
import hcm.auth.billing.RazorpayService;
import hcm.auth.commons.OtpService;
import hcm.auth.commons.TenantSchemaService;
import hcm.auth.commons.TokenService;
import hcm.auth.config.PlanRoleConfig;
import hcm.auth.notification.EmailRequest;
import hcm.auth.notification.EmailTemplate;
import hcm.auth.notification.NotificationService;
import hcm.auth.dto.request.*;
import hcm.auth.dto.response.AuthResponse;
import hcm.auth.dto.response.TenantRegistrationResponse;
import hcm.auth.entity.*;
import hcm.auth.entity.Tenant.SubscriptionPlan;
import hcm.auth.entity.User.UserSide;
import hcm.auth.entity.User.UserStatus;
import hcm.auth.exception.*;
import hcm.auth.repository.*;
import hcm.auth.service.TenantAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class TenantAuthServiceImpl implements TenantAuthService {

    private static final int    MAX_FAILED_LOGINS = 5;
    private static final int    LOCK_MINUTES      = 15;
    private static final String GENERIC_AUTH_ERR  = "Invalid email or password";

    private final UserRepository         userRepository;
    private final TenantRepository       tenantRepository;
    private final RoleRepository         roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final OtpService             otpService;
    private final TokenService           tokenService;
    private final TenantSchemaService    tenantSchemaService;
    private final PasswordEncoder        passwordEncoder;
    private final RazorpayService        razorpayService;
    private final NotificationService    notificationService;
    private final LoginAttemptService    loginAttemptService;
    private final AuditService           auditService;
    private final SubscriptionHistoryRepository subscriptionHistoryRepository;
    private final hcm.auth.security.mfa.TotpService totpService;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Value("${platform.base-domain:hcmplatform.com}")
    private String platformBaseDomain;

    @Value("${razorpay.trial-days:30}")
    private int trialDays;

    @Value("${trial.max-employees:15}")
    private int trialMaxEmployees;

    // ─────────────────────────────────────────────────────────
    // REGISTER TENANT + ORG ADMIN  (atomic with schema rollback)
    // ─────────────────────────────────────────────────────────
    @Override
    @Transactional
    public TenantRegistrationResponse registerTenant(TenantRegisterRequest request) {

        if (userRepository.existsByEmail(request.getAdminEmail())) {
            throw new DuplicateResourceException(
                    "Email already registered: " + request.getAdminEmail());
        }

        String subdomain = normalizeSubdomain(request.getSubdomain());
        if (tenantRepository.existsBySubdomainIgnoreCase(subdomain)) {
            throw new DuplicateResourceException(
                    "Subdomain already taken: " + subdomain);
        }

        String slug       = generateSlug(request.getOrgName());
        String schemaName = generateSchemaName(slug);

        // Trial signups always start on the TRIAL plan; paid plan is chosen later.
        SubscriptionPlan plan = SubscriptionPlan.TRIAL;

        // Pre-create skeleton tenant so we can register with Razorpay using its UUID.
        Tenant tenant = Tenant.builder()
                .name(request.getOrgName())
                .slug(slug)
                .subdomain(subdomain)
                .schemaName(schemaName)
                .email(request.getAdminEmail())
                .phone(request.getAdminPhone())
                .industry(request.getIndustry())
                .country(request.getCountry()  != null ? request.getCountry()  : "IN")
                .timezone(request.getTimezone() != null ? request.getTimezone() : "Asia/Kolkata")
                .tenantStatus(Tenant.TenantStatus.TRIAL)
                .plan(plan)
                .maxEmployees(PlanRoleConfig.getMaxEmployeesForPlan(plan))
                .trialEndsAt(LocalDateTime.now().plusDays(trialDays))
                .employeeCount(0)
                .build();

        tenant = tenantRepository.save(tenant);

        // Razorpay: customer record + validate payment method captured by the frontend.
        // OTT model: no payment method = no trial.
        String adminFullName = request.getAdminFirstName() + " " + request.getAdminLastName();
        String customerId    = razorpayService.createCustomer(tenant, request.getAdminEmail(), adminFullName);
        razorpayService.validatePaymentMethod(customerId, request.getRazorpayPaymentMethodId());
        tenant.setRazorpayCustomerId(customerId);
        tenant.setPaymentMethodId(request.getRazorpayPaymentMethodId());
        tenant.setPaymentMethodStatus(Tenant.PaymentMethodStatus.ACTIVE);

        // Create dedicated Postgres schema. DDL auto-commits in Postgres,
        // so register a rollback hook that drops the schema if the surrounding
        // JPA transaction fails before commit.
        tenantSchemaService.createTenantSchema(schemaName);
        registerSchemaDropOnRollback(schemaName);

        Role orgAdminRole = roleRepository.findByName("ROLE_ORG_ADMIN")
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ROLE_ORG_ADMIN not found. Run DB migrations first."));

        User orgAdmin = User.builder()
                .tenantFk(tenant.getId())
                .email(request.getAdminEmail())
                .passwordHash(passwordEncoder.encode(request.getAdminPassword()))
                .firstName(request.getAdminFirstName())
                .lastName(request.getAdminLastName())
                .phone(request.getAdminPhone())
                .side(UserSide.TENANT)
                .userStatus(UserStatus.ACTIVE)
                .emailVerified(false)
                .passwordChangedAt(LocalDateTime.now())
                .build();
        orgAdmin.getRoles().add(orgAdminRole);
        userRepository.save(orgAdmin);

        // Send welcome + email-verification OTP only after commit so a mail outage
        // does not orphan tenant data or trigger the schema drop. Also publish
        // TenantCreated for downstream services (Employee, Attendance, Payroll).
        final User adminRef = orgAdmin;
        final Tenant tenantRef = tenant;
        final String adminFirstNameRef = request.getAdminFirstName();
        final String brandedUrlRef = "https://" + subdomain + "." + platformBaseDomain;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                otpService.generateAndSendOtp(adminRef, OtpToken.OtpPurpose.EMAIL_VERIFICATION);

                notificationService.enqueue(EmailRequest.builder()
                        .template(EmailTemplate.WELCOME_TENANT)
                        .to(adminRef.getEmail())
                        .tenant(tenantRef)
                        .variables(java.util.Map.of(
                                "adminFirstName",    adminFirstNameRef,
                                "orgName",           tenantRef.getName(),
                                "trialDays",         trialDays,
                                "trialMaxEmployees", trialMaxEmployees,
                                "trialEndsAt",       tenantRef.getTrialEndsAt()
                        ))
                        .build());

                // Sibling services listen on this — Spring event in-process today,
                // Kafka topic when kafka.enabled=true.
                eventPublisher.publishEvent(new hcm.auth.event.TenantCreatedEvent(
                        tenantRef, adminRef.getEmail(), brandedUrlRef));
            }
        });

        // Subscription history: trial start.
        subscriptionHistoryRepository.save(SubscriptionHistory.builder()
                .tenant(tenant)
                .eventType(SubscriptionHistory.EventType.TRIAL_STARTED)
                .toPlan(plan.name())
                .toStatus(Tenant.TenantStatus.TRIAL.name())
                .notes(trialDays + "-day trial")
                .build());

        // Audit: tenant registered.
        auditService.log(AuditAction.TENANT_REGISTERED, orgAdmin,
                "TENANT", tenant.getUuid().toString(),
                java.util.Map.of(
                        "slug", slug, "subdomain", subdomain, "plan", plan.name()));

        log.info("Tenant registered: {} | slug: {} | schema: {} | admin: {}",
                tenant.getName(), slug, schemaName, request.getAdminEmail());

        List<String> roleNames = PlanRoleConfig.getRolesForPlan(plan);
        return TenantRegistrationResponse.builder()
                .tenantId(tenant.getUuid().toString())
                .orgName(tenant.getName())
                .slug(slug)
                .subdomain(subdomain)
                .brandedUrl("https://" + subdomain + "." + platformBaseDomain)
                .schemaName(schemaName)
                .adminEmail(request.getAdminEmail())
                .plan(plan.name())
                .maxEmployees(PlanRoleConfig.getMaxEmployeesForPlan(plan))
                .rolesAssigned(roleNames)
                .trialEndsAt(tenant.getTrialEndsAt())
                .razorpayCustomerId(tenant.getRazorpayCustomerId())
                .message("Welcome! Your " + trialDays + "-day free trial has started. "
                        + "Up to 15 employees during trial. "
                        + "A verification email has been sent to " + request.getAdminEmail() + ". "
                        + "Your branded login URL: https://" + subdomain + "." + platformBaseDomain)
                .build();
    }

    private String normalizeSubdomain(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase();
        if (s.length() < 3) {
            throw new BadRequestException("Subdomain must be at least 3 characters");
        }
        // Block reserved subdomains
        if (java.util.Set.of("www", "api", "admin", "auth", "app", "mail", "blog")
                .contains(s)) {
            throw new BadRequestException("Subdomain is reserved: " + s);
        }
        return s;
    }

    // ─────────────────────────────────────────────────────────
    // LOGIN (password + optional MFA)
    // ─────────────────────────────────────────────────────────
    @Override
    @Transactional
    public AuthResponse login(LoginRequest request, HttpServletRequest httpReq, HttpServletResponse httpResp) {

        User user = userRepository.findTenantUserByEmail(request.getEmail()).orElse(null);
        if (user == null) {
            loginAttemptService.record(request.getEmail(), UserSide.TENANT, null,
                    false, LoginAttempt.FailureReason.NO_SUCH_USER, httpReq);
            throw new BadRequestException(GENERIC_AUTH_ERR);
        }

        try {
            ensureTenantActive(user);
        } catch (RuntimeException ex) {
            loginAttemptService.record(request.getEmail(), UserSide.TENANT, user,
                    false, LoginAttempt.FailureReason.TENANT_SUSPENDED, httpReq);
            throw ex;
        }
        try {
            ensureLoginAllowed(user);
        } catch (RuntimeException ex) {
            loginAttemptService.record(request.getEmail(), UserSide.TENANT, user,
                    false, LoginAttempt.FailureReason.ACCOUNT_LOCKED, httpReq);
            throw ex;
        }

        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            handleFailedLogin(user);
            loginAttemptService.record(request.getEmail(), UserSide.TENANT, user,
                    false, LoginAttempt.FailureReason.BAD_PASSWORD, httpReq);
            throw new BadRequestException(GENERIC_AUTH_ERR);
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);

        if (user.isMfaEnabled()) {
            // Email-OTP MFA sends a fresh code now; TOTP MFA just gates the response.
            if (user.getMfaMethod() == User.MfaMethod.EMAIL) {
                otpService.generateAndSendOtp(user, OtpToken.OtpPurpose.MFA);
            }
            userRepository.save(user);
            loginAttemptService.record(request.getEmail(), UserSide.TENANT, user,
                    false, LoginAttempt.FailureReason.MFA_REQUIRED, httpReq);
            return AuthResponse.builder()
                    .mfaRequired(true)
                    .user(tokenService.buildUserInfo(user))
                    .build();
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        loginAttemptService.record(request.getEmail(), UserSide.TENANT, user,
                true, LoginAttempt.FailureReason.OK, httpReq);
        auditService.log(AuditAction.LOGIN_SUCCESS, user, java.util.Map.of("mfa", false));
        return tokenService.buildAuthResponse(user, httpReq, httpResp);
    }

    @Override
    @Transactional
    public AuthResponse verifyMfa(MfaVerifyRequest request, HttpServletRequest httpReq, HttpServletResponse httpResp) {

        User user = userRepository.findTenantUserByEmail(request.getEmail())
                .orElseThrow(() -> new BadRequestException(GENERIC_AUTH_ERR));

        ensureTenantActive(user);
        ensureLoginAllowed(user);

        try {
            verifyMfaCode(user, request.getOtp());
        } catch (RuntimeException ex) {
            loginAttemptService.record(request.getEmail(), UserSide.TENANT, user,
                    false, LoginAttempt.FailureReason.MFA_BAD_CODE, httpReq);
            throw ex;
        }

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        loginAttemptService.record(request.getEmail(), UserSide.TENANT, user,
                true, LoginAttempt.FailureReason.OK, httpReq);
        auditService.log(AuditAction.MFA_VERIFIED, user, java.util.Map.of());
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

    // ─────────────────────────────────────────────────────────
    // FORGOT / RESET PASSWORD
    // ─────────────────────────────────────────────────────────
    @Override
    @Transactional
    public void sendPasswordResetOtp(String email) {
        userRepository.findTenantUserByEmail(email).ifPresent(user -> {
            otpService.generateAndSendOtp(user, OtpToken.OtpPurpose.RESET_PASSWORD);
            auditService.log(AuditAction.PASSWORD_RESET_REQUESTED, user, java.util.Map.of());
        });
    }

    @Override
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {

        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new ValidationException("Passwords do not match");
        }

        User user = userRepository.findTenantUserByEmail(request.getEmail())
                .orElseThrow(() -> new InvalidOtpException("Invalid or expired reset OTP"));

        otpService.verifyOtp(user, request.getOtp(), OtpToken.OtpPurpose.RESET_PASSWORD);

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordChangedAt(LocalDateTime.now());
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        if (user.getUserStatus() == UserStatus.LOCKED) {
            user.setUserStatus(UserStatus.ACTIVE);
        }

        // Revoke all refresh tokens — force re-login on every device
        refreshTokenRepository.revokeAllByUserId(user.getId());
        userRepository.save(user);

        auditService.log(AuditAction.PASSWORD_RESET_COMPLETED, user, java.util.Map.of());
        log.info("Password reset completed for user: {}", user.getEmail());
    }

    // ─────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────

    private void ensureTenantActive(User user) {
        Tenant tenant = user.getTenant();
        if (tenant == null) {
            throw new BadRequestException(GENERIC_AUTH_ERR);
        }
        if (tenant.getTenantStatus() == Tenant.TenantStatus.SUSPENDED) {
            throw new AccountInactiveException(
                    "Your organization's account is suspended. Contact your administrator.");
        }
    }

    private void ensureLoginAllowed(User user) {
        if (user.isCurrentlyLocked()) {
            throw new AccountLockedException(
                    "Account locked until " + user.getLockedUntil() + ". Try again later.");
        }
        if (user.getUserStatus() == UserStatus.LOCKED) {
            throw new AccountLockedException("Account is locked. Contact your HR Admin.");
        }
        if (user.getUserStatus() == UserStatus.INACTIVE) {
            throw new AccountInactiveException("Account is inactive. Contact your HR Admin.");
        }
    }

    private void handleFailedLogin(User user) {
        int attempts = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(attempts);
        if (attempts >= MAX_FAILED_LOGINS) {
            user.setLockedUntil(LocalDateTime.now().plusMinutes(LOCK_MINUTES));
            log.warn("Account locked: {} ({} failed attempts)", user.getEmail(), attempts);
        }
        userRepository.save(user);
    }

    /** Verify the submitted MFA code using whichever method the user opted into. */
    private void verifyMfaCode(User user, String submittedCode) {
        if (user.getMfaMethod() == User.MfaMethod.TOTP) {
            boolean ok = totpService.verifyCode(user.getMfaSecret(), submittedCode)
                      || totpService.consumeBackupCode(user, submittedCode);
            if (!ok) {
                throw new hcm.auth.exception.InvalidOtpException("Incorrect code. Please try again.");
            }
            // consumeBackupCode mutates user.backupCodesJson; persist before returning.
            userRepository.save(user);
        } else {
            otpService.verifyOtp(user, submittedCode, OtpToken.OtpPurpose.MFA);
        }
    }

    private void registerSchemaDropOnRollback(String schemaName) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    log.warn("Transaction rolled back — dropping schema {}", schemaName);
                    tenantSchemaService.safeDropSchema(schemaName);
                }
            }
        });
    }

    private String generateSlug(String orgName) {
        String base = orgName.toLowerCase()
                .replaceAll("[^a-z0-9\\s]", "")
                .replaceAll("\\s+", "-")
                .replaceAll("-+", "-")
                .trim();
        if (base.endsWith("-")) base = base.substring(0, base.length() - 1);

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6);
        String slug   = base + "-" + suffix;
        int attempts = 0;
        while (tenantRepository.existsBySlug(slug) && attempts < 5) {
            suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6);
            slug   = base + "-" + suffix;
            attempts++;
        }
        return slug;
    }

    private String generateSchemaName(String slug) {
        return "tenant_" + slug.replace("-", "_");
    }
}
