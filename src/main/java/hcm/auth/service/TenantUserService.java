package hcm.auth.service;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.commons.OtpService;
import hcm.auth.dto.request.CreateTenantUserRequest;
import hcm.auth.dto.response.CreateTenantUserResponse;
import hcm.auth.entity.OtpToken;
import hcm.auth.entity.Role;
import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.exception.BadRequestException;
import hcm.auth.exception.DuplicateResourceException;
import hcm.auth.exception.ForbiddenException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.RefreshTokenRepository;
import hcm.auth.repository.RoleRepository;
import hcm.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Business-logic entry point for tenant-scoped user management.
 *
 * <p>Single source of truth used by:</p>
 * <ul>
 *   <li>{@link hcm.auth.controller.InternalUserController} — Feign path called
 *       by employee-service during employee onboarding.</li>
 *   <li>{@code TenantUserController} — browser-facing admin surface for
 *       tenant-admins and HR managers.</li>
 * </ul>
 *
 * <p>Every mutation is tenant-scoped and enforces "same-tenant" as defence
 * in depth on top of {@code @PreAuthorize}.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TenantUserService {

    private static final String DEFAULT_ROLE = "EMPLOYEE";

    private final UserRepository         userRepository;
    private final RoleRepository         roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder        passwordEncoder;
    private final OtpService             otpService;
    private final AuditService           auditService;

    // ─── Read ────────────────────────────────────────────────

    public Page<User> search(User caller, String roleCode, User.UserStatus status,
                             String search, Pageable pageable) {
        UUID tenantFk = requireTenantFk(caller);
        String normalized = search == null || search.isBlank() ? null : search.trim();
        String role = roleCode == null || roleCode.isBlank() ? null : roleCode.trim();
        return userRepository.searchByTenant(tenantFk, role, status, normalized, pageable);
    }

    // ─── Create ──────────────────────────────────────────────

    @Transactional
    public CreateTenantUserResponse createTenantUser(User caller, CreateTenantUserRequest request) {
        Tenant tenant = requireTenant(caller);

        // Defence-in-depth: body's tenantUuid must match caller's tenant
        if (!tenant.getUuid().equals(request.getTenantUuid())) {
            throw new ForbiddenException("Cannot create users in another tenant");
        }

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new DuplicateResourceException(
                    "Email already registered: " + request.getEmail());
        }

        List<String> requestedCodes = (request.getRoleNames() != null && !request.getRoleNames().isEmpty())
                ? request.getRoleNames()
                : List.of(DEFAULT_ROLE);
        Set<Role> roles = resolveRoles(requestedCodes, tenant.getId());
        if (roles.isEmpty()) {
            throw new BadRequestException("None of the requested roles exist: " + requestedCodes);
        }

        User user = User.builder()
                .tenantFk(tenant.getId())
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getTemporaryPassword()))
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .phone(request.getPhone())
                .side(User.UserSide.TENANT)
                .userStatus(User.UserStatus.PENDING_ACTIVATION)
                .emailVerified(false)
                .passwordChangedAt(LocalDateTime.now())
                .roles(roles)
                .build();
        user = userRepository.save(user);

        boolean invited = false;
        if (request.isSendInviteEmail()) {
            try {
                otpService.generateAndSendOtp(user, OtpToken.OtpPurpose.EMAIL_VERIFICATION);
                invited = true;
            } catch (Exception ex) {
                // Never break the create tx on a downstream email failure.
                log.warn("Invite email failed for {} — user created anyway: {}",
                        user.getEmail(), ex.getMessage());
            }
        }

        auditService.log(AuditAction.USER_CREATED, caller,
                "USER", user.getUuid().toString(),
                Map.of("email", user.getEmail(),
                       "roles", requestedCodes,
                       "invited", invited));

        log.info("Tenant user created by {} for tenant {}: {}",
                caller.getEmail(), tenant.getSlug(), user.getEmail());

        return CreateTenantUserResponse.builder()
                .userUuid(user.getUuid())
                .email(user.getEmail())
                .invited(invited)
                .build();
    }

    // ─── Status change ───────────────────────────────────────

    /**
     * Transition a user to a new status. Deactivation ({@code INACTIVE} or
     * {@code LOCKED}) also revokes every refresh token for that user so they
     * are kicked off all devices immediately.
     */
    @Transactional
    public User updateStatus(User caller, UUID targetUuid, User.UserStatus newStatus) {
        User target = requireSameTenant(caller, targetUuid);
        User.UserStatus previous = target.getUserStatus();
        if (previous == newStatus) return target;

        target.setUserStatus(newStatus);

        boolean inactive = newStatus == User.UserStatus.INACTIVE
                        || newStatus == User.UserStatus.LOCKED;
        if (inactive) {
            refreshTokenRepository.revokeAllByUserId(target.getId());
        }

        auditService.log(
                inactive ? AuditAction.USER_DEACTIVATED : AuditAction.USER_STATUS_CHANGED,
                caller, "USER", target.getUuid().toString(),
                Map.of("from", previous.name(),
                       "to",   newStatus.name(),
                       "targetEmail", target.getEmail()));

        log.info("User status changed by {}: {} ({} → {})",
                caller.getEmail(), target.getEmail(), previous, newStatus);
        return target;
    }

    // ─── Role reassignment ───────────────────────────────────

    /**
     * Replace the target user's role assignments with the given role UUIDs.
     * Preserves the "at least one role" invariant, enforces same-tenant scope
     * on custom roles, and bumps token_version so cached JWT authorities are
     * refreshed on the next request.
     */
    @Transactional
    public User replaceRoles(User caller, UUID targetUuid, List<UUID> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            throw new BadRequestException("At least one role is required");
        }
        User target = requireSameTenant(caller, targetUuid);
        UUID tenantId = target.getTenant().getId();

        Set<Role> resolved = new LinkedHashSet<>();
        for (UUID roleId : roleIds) {
            if (roleId == null) continue;
            Role role = roleRepository.findById(roleId)
                    .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleId));
            // System roles are shared globally; custom roles must belong to the caller's tenant.
            if (!role.isSystem() && (role.getTenantFk() == null || !role.getTenantFk().equals(tenantId))) {
                throw new ForbiddenException("Role does not belong to your tenant: " + roleId);
            }
            resolved.add(role);
        }
        if (resolved.isEmpty()) {
            throw new BadRequestException("None of the requested roles could be resolved");
        }

        List<String> previous = target.getRoles().stream()
                .map(Role::getCode)
                .sorted()
                .collect(java.util.stream.Collectors.toList());
        List<String> next = resolved.stream()
                .map(Role::getCode)
                .sorted()
                .collect(java.util.stream.Collectors.toList());

        target.setRoles(resolved);
        target.setTokenVersion(target.getTokenVersion() + 1);   // invalidate cached JWT authorities

        auditService.log(AuditAction.PERMISSIONS_UPDATED, caller,
                "USER", target.getUuid().toString(),
                Map.of("targetEmail", target.getEmail(),
                       "from", previous,
                       "to",   next));

        log.info("Roles updated by {} for {}: {} → {}",
                caller.getEmail(), target.getEmail(), previous, next);
        return target;
    }

    // ─── Helpers ─────────────────────────────────────────────

    /**
     * Resolve role codes against tenant-scoped custom roles first, then system
     * roles. Case-insensitive. Silently skips codes that don't match either.
     */
    private Set<Role> resolveRoles(List<String> roleCodes, UUID tenantId) {
        Set<Role> resolved = new HashSet<>();
        for (String code : roleCodes) {
            if (code == null || code.isBlank()) continue;
            String upper = code.trim().toUpperCase();
            roleRepository.findByCodeAndTenantFk(upper, tenantId)
                    .or(() -> roleRepository.findByCode(upper).filter(Role::isSystem))
                    .ifPresent(resolved::add);
        }
        return resolved;
    }

    private static Tenant requireTenant(User caller) {
        if (caller.getTenant() == null) {
            throw new ForbiddenException("Caller has no tenant scope");
        }
        return caller.getTenant();
    }

    private static UUID requireTenantFk(User caller) {
        if (caller.getTenantFk() == null) {
            throw new ForbiddenException("Caller has no tenant scope");
        }
        return caller.getTenantFk();
    }

    private User requireSameTenant(User caller, UUID targetUuid) {
        User target = userRepository.findByUuid(targetUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (caller.getTenant() == null || target.getTenant() == null
                || !caller.getTenant().getId().equals(target.getTenant().getId())) {
            throw new ForbiddenException("Cross-tenant user modification denied");
        }
        return target;
    }
}
