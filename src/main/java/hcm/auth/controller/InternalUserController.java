package hcm.auth.controller;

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
import hcm.auth.commons.OtpService;
import hcm.auth.repository.RoleRepository;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Internal endpoints called by sibling services via Feign.
 * Caller authenticates with the original user's JWT (propagated by FeignAuthInterceptor);
 * RBAC is enforced via @PreAuthorize.
 */
@RestController
@RequestMapping("/api/auth/internal")
@RequiredArgsConstructor
@Slf4j
public class InternalUserController {

    private static final String DEFAULT_ROLE = "ROLE_EMPLOYEE";

    private final UserRepository   userRepository;
    private final TenantRepository tenantRepository;
    private final RoleRepository   roleRepository;
    private final PasswordEncoder  passwordEncoder;
    private final OtpService       otpService;

    /**
     * Create a tenant login user. Called by employee-service during employee onboarding.
     */
    @PostMapping("/users")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_HR_ADMIN','ROLE_HR_EXECUTIVE')")
    @Transactional
    public ResponseEntity<CreateTenantUserResponse> createTenantUser(
            @Valid @RequestBody CreateTenantUserRequest request,
            Authentication authentication) {

        UUID callerUserUuid = UUID.fromString(authentication.getPrincipal().toString());
        User caller = userRepository.findByUuid(callerUserUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Caller not found"));

        // Defence-in-depth: the requested tenantUuid must match the caller's tenant
        if (caller.getTenant() == null
                || !caller.getTenant().getUuid().equals(request.getTenantUuid())) {
            throw new ForbiddenException("Cannot create users in another tenant");
        }
        Tenant tenant = caller.getTenant();

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new DuplicateResourceException(
                    "Email already registered: " + request.getEmail());
        }

        List<String> roleNames = (request.getRoleNames() != null && !request.getRoleNames().isEmpty())
                ? request.getRoleNames()
                : List.of(DEFAULT_ROLE);

        Set<Role> roles = new HashSet<>(roleRepository.findSystemRolesByNames(roleNames));
        if (roles.isEmpty()) {
            throw new BadRequestException("None of the requested roles exist: " + roleNames);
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
                log.warn("Invite email failed for {} — user created anyway: {}",
                        user.getEmail(), ex.getMessage());
            }
        }

        log.info("Tenant user created by {} for tenant {}: {}",
                caller.getEmail(), tenant.getSlug(), user.getEmail());

        return ResponseEntity.status(HttpStatus.CREATED).body(
                CreateTenantUserResponse.builder()
                        .userUuid(user.getUuid())
                        .email(user.getEmail())
                        .invited(invited)
                        .build());
    }
}
