package hcm.auth.service;

import hcm.auth.entity.Role;
import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.event.AuthNotificationPublisher;
import hcm.auth.event.payload.EmployeeCreatedPayload;
import hcm.auth.repository.RoleRepository;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
 * Provisions a login account for an employee based on the EMPLOYEE_CREATED
 * Kafka event. Idempotent: repeated events (retries, replays) for the same
 * email are a no-op (email is globally unique in the platform {@code users}
 * table — see {@code V1__init.sql} line 158).
 *
 * <p>This is the canonical path invoked from three flows (per SRS §31):</p>
 * <ol>
 *   <li>Bulk employee import from Excel/CSV.</li>
 *   <li>Manual single-employee create in employee-service — currently also
 *       calls the Feign path {@code /api/auth/internal/users}. Both paths
 *       are safe: whichever wins the race first creates the user; the other
 *       one hits the idempotency check and no-ops.</li>
 *   <li>Auto-hire when a candidate accepts an offer (CANDIDATE_HIRED →
 *       employee-service creates Employee → publishes EMPLOYEE_CREATED).</li>
 * </ol>
 *
 * <p>Follows the exact same creation pattern as
 * {@code InternalUserController#createTenantUser} — {@code UserSide.TENANT},
 * {@code UserStatus.PENDING_ACTIVATION}, {@code emailVerified = false} — so
 * the two paths converge on the same "first-login lock" behaviour.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmployeeUserProvisioner {

    private static final String DEFAULT_ROLE = "EMPLOYEE";

    private final UserRepository            userRepository;
    private final TenantRepository          tenantRepository;
    private final RoleRepository            roleRepository;
    private final PasswordEncoder           passwordEncoder;
    private final AuthNotificationPublisher notifier;

    /**
     * @param tenantSchema the schema name from the Kafka envelope, e.g. {@code company_acme}
     * @param payload      the EMPLOYEE_CREATED payload
     * @return the created (or pre-existing, on idempotent retry) user's UUID,
     *         or {@code Optional.empty()} if the tenant could not be resolved.
     */
    @Transactional
    public Optional<UUID> provisionFromEvent(String tenantSchema, EmployeeCreatedPayload payload) {
        if (payload == null || payload.workEmail() == null || payload.workEmail().isBlank()) {
            log.warn("EMPLOYEE_CREATED payload missing workEmail — skipping user provision");
            return Optional.empty();
        }

        // 1. Resolve tenant by schema name (envelope-supplied)
        //    Requires TenantRepository.findBySchemaName(String) — see patch note.
        Optional<Tenant> tenantOpt = tenantRepository.findBySchemaName(tenantSchema);
        if (tenantOpt.isEmpty()) {
            log.warn("Cannot resolve tenant for schema {} — dropping EMPLOYEE_CREATED for {}",
                    tenantSchema, payload.workEmail());
            return Optional.empty();
        }
        Tenant tenant = tenantOpt.get();

        // 2. Idempotency check — email is globally unique across the users table
        Optional<User> existing = userRepository.findByEmail(payload.workEmail());
        if (existing.isPresent()) {
            log.debug("User already exists for email={} (tenant={}) — no-op (idempotent)",
                    payload.workEmail(), tenantSchema);
            return Optional.of(existing.get().getId());
        }

        // 3. Determine the raw password
        String rawPassword = payload.temporaryPassword();
        if (rawPassword == null || rawPassword.isBlank()) {
            rawPassword = defaultTempPassword(payload.companyCode());
            log.info("EMPLOYEE_CREATED for {} had no temporaryPassword — derived {}",
                    payload.workEmail(), maskPassword(rawPassword));
        }

        // 4. Resolve roles — default to EMPLOYEE if none specified. Prefer
        //    tenant-scoped custom roles, fall back to system roles.
        List<String> requestedCodes = payload.roleCodes();
        if (requestedCodes == null || requestedCodes.isEmpty()) {
            requestedCodes = List.of(DEFAULT_ROLE);
        }
        Set<Role> roles = resolveRoles(requestedCodes, tenant);
        if (roles.isEmpty()) {
            log.warn("None of the requested roles {} exist for tenant {} — falling back to system EMPLOYEE role",
                    requestedCodes, tenantSchema);
            roleRepository.findByCode(DEFAULT_ROLE).ifPresent(roles::add);
        }

        // 5. Create the user — mirror InternalUserController's shape exactly
        User user = User.builder()
                .tenantFk(tenant.getId())
                .email(payload.workEmail())
                .passwordHash(passwordEncoder.encode(rawPassword))
                .firstName(nullSafe(payload.firstName(), "Employee"))
                .lastName(nullSafe(payload.lastName(), payload.workEmail()))
                .phone(payload.mobileNumber())
                .side(User.UserSide.TENANT)
                .userStatus(User.UserStatus.PENDING_ACTIVATION)   // → forces email verification / password reset on first login
                .emailVerified(false)
                .passwordChangedAt(LocalDateTime.now())
                .roles(roles)
                .build();

        User saved = userRepository.save(user);
        log.info("Provisioned auth user {} for tenant {} (source={}, employeeUuid={})",
                saved.getEmail(), tenantSchema, payload.createdVia(), payload.employeeUuid());

        // 6. Emit welcome-email notification if requested. The publisher writes
        //    to the SEND_EMAIL topic; notification-service resolves the template
        //    and does the actual SMTP send (SRS §25).
        if (Boolean.TRUE.equals(payload.sendWelcomeEmail())) {
            try {
                String companyName = tenant.getName() != null ? tenant.getName() : tenant.getSlug();
                String loginUrl    = "https://" + tenant.getSubdomain() + ".hcmplatform.com/login";
                String fullName    = (saved.getFirstName() == null ? "" : saved.getFirstName()).trim()
                                    + " "
                                    + (saved.getLastName()  == null ? "" : saved.getLastName()).trim();
                notifier.publishWelcomeEmail(
                        tenantSchema,
                        saved.getEmail(),
                        fullName.trim().isEmpty() ? saved.getEmail() : fullName.trim(),
                        companyName,
                        tenant.getSlug(),
                        rawPassword,
                        loginUrl);
                log.debug("WELCOME_EMPLOYEE queued for {} on tenant {}",
                        saved.getEmail(), tenantSchema);
            } catch (Exception ex) {
                // Never break the provisioning transaction because of a
                // downstream publish issue. The row exists; the user can still
                // request a password reset.
                log.warn("Failed to queue welcome email for {}: {}",
                        saved.getEmail(), ex.getMessage());
            }
        }

        return Optional.of(saved.getId());
    }

    // ─────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────

    private Set<Role> resolveRoles(List<String> roleCodes, Tenant tenant) {
        Set<Role> roles = new HashSet<>();
        for (String code : roleCodes) {
            if (code == null || code.isBlank()) continue;
            String upper = code.toUpperCase();
            // Prefer tenant-scoped custom role if it exists; fall back to system role
            roleRepository.findByCodeAndTenantFk(upper, tenant.getId())
                    .or(() -> roleRepository.findByCode(upper).filter(Role::isSystem))
                    .ifPresent(roles::add);
        }
        return roles;
    }

    /** SRS §16 default first-login password: {CompanyCode}@123 (e.g. Acme@123). */
    private static String defaultTempPassword(String companyCode) {
        if (companyCode == null || companyCode.isBlank()) return "Welcome@123";
        String s = companyCode.trim().toLowerCase();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1) + "@123";
    }

    private static String nullSafe(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value;
    }

    /** Log helper — never log full plaintext, only length. */
    private static String maskPassword(String p) {
        return p == null ? "<null>" : "<" + p.length() + " chars>";
    }
}
