package hcm.auth.controller;

import hcm.auth.dto.request.CreateTenantUserRequest;
import hcm.auth.dto.response.CreateTenantUserResponse;
import hcm.auth.entity.User;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.UserRepository;
import hcm.auth.service.TenantUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Feign-facing endpoint kept for cross-service compatibility. Called by
 * employee-service during employee onboarding.
 *
 * <p>The tenant admin-facing surface lives at {@code /api/auth/tenant/users}
 * ({@link TenantUserController}); both routes delegate to {@link TenantUserService}
 * to keep the create semantics identical.</p>
 */
@RestController
@RequestMapping("/api/auth/internal")
@RequiredArgsConstructor
public class InternalUserController {

    private final UserRepository    userRepository;
    private final TenantUserService tenantUserService;

    @PostMapping("/users")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN','HR_MANAGER')")
    public ResponseEntity<CreateTenantUserResponse> createTenantUser(
            @Valid @RequestBody CreateTenantUserRequest request,
            Authentication authentication) {

        User caller = resolveCaller(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(tenantUserService.createTenantUser(caller, request));
    }

    private User resolveCaller(Authentication authentication) {
        UUID uuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("Caller not found"));
    }
}
