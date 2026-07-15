package hcm.auth.controller;

import hcm.auth.dto.request.CreateTenantUserRequest;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.CreateTenantUserResponse;
import hcm.auth.entity.Role;
import hcm.auth.entity.User;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.UserRepository;
import hcm.auth.service.TenantUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Tenant-admin surface for user management (SRS §7 dynamic RBAC / §16 lifecycle).
 * Every endpoint is tenant-scoped; the caller's tenant is derived from their JWT
 * and enforced as defence-in-depth inside {@link TenantUserService}.
 */
@RestController
@RequestMapping("/api/auth/tenant/users")
@RequiredArgsConstructor
public class TenantUserController {

    private final UserRepository    userRepository;
    private final TenantUserService tenantUserService;

    // ─── List ────────────────────────────────────────────────

    @GetMapping
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN','HR_MANAGER')")
    public ResponseEntity<ApiResponse<Page<TenantUserResponse>>> list(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) User.UserStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "25") int size,
            Authentication authentication) {

        User caller = resolveCaller(authentication);
        Pageable pageable = PageRequest.of(page, Math.min(size, 100),
                Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<TenantUserResponse> result = tenantUserService
                .search(caller, role, status, search, pageable)
                .map(TenantUserController::toResponse);

        return ResponseEntity.ok(ApiResponse.success("Users", result));
    }

    // ─── Create ──────────────────────────────────────────────

    @PostMapping
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN','HR_MANAGER')")
    public ResponseEntity<ApiResponse<CreateTenantUserResponse>> create(
            @Valid @RequestBody CreateTenantUserRequest request,
            Authentication authentication) {

        User caller = resolveCaller(authentication);
        CreateTenantUserResponse created = tenantUserService.createTenantUser(caller, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("User created", created));
    }

    // ─── Status change ───────────────────────────────────────

    @PatchMapping("/{userUuid}/status")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN','HR_MANAGER')")
    public ResponseEntity<ApiResponse<TenantUserResponse>> updateStatus(
            @PathVariable UUID userUuid,
            @Valid @RequestBody UpdateStatusRequest body,
            Authentication authentication) {

        User caller  = resolveCaller(authentication);
        User updated = tenantUserService.updateStatus(caller, userUuid, body.getStatus());
        return ResponseEntity.ok(ApiResponse.success("Status updated", toResponse(updated)));
    }

    // ─── Role reassignment ───────────────────────────────────

    @PatchMapping("/{userUuid}/roles")
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    public ResponseEntity<ApiResponse<TenantUserResponse>> replaceRoles(
            @PathVariable UUID userUuid,
            @Valid @RequestBody ReplaceRolesRequest body,
            Authentication authentication) {

        User caller  = resolveCaller(authentication);
        User updated = tenantUserService.replaceRoles(caller, userUuid, body.getRoleIds());
        return ResponseEntity.ok(ApiResponse.success("Roles updated", toResponse(updated)));
    }

    // ─── Helpers ─────────────────────────────────────────────

    private User resolveCaller(Authentication authentication) {
        UUID uuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("Caller not found"));
    }

    private static TenantUserResponse toResponse(User u) {
        return TenantUserResponse.builder()
                .id(u.getUuid())
                .email(u.getEmail())
                .firstName(u.getFirstName())
                .lastName(u.getLastName())
                .phone(u.getPhone())
                .status(u.getUserStatus().name())
                .emailVerified(u.isEmailVerified())
                .mfaEnabled(u.isMfaEnabled())
                .lastLoginAt(u.getLastLoginAt())
                .createdAt(u.getCreatedAt())
                .roles(u.getRoles().stream().map(Role::getCode).sorted().collect(Collectors.toList()))
                .build();
    }

    // ─── Request/Response DTOs (endpoint-local) ──────────────

    @Data public static class UpdateStatusRequest {
        @NotNull private User.UserStatus status;
    }

    @Data public static class ReplaceRolesRequest {
        @NotEmpty private List<UUID> roleIds;
    }

    @lombok.Builder
    @lombok.Data
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class TenantUserResponse {
        private UUID          id;
        private String        email;
        private String        firstName;
        private String        lastName;
        private String        phone;
        private String        status;
        private boolean       emailVerified;
        private boolean       mfaEnabled;
        private LocalDateTime lastLoginAt;
        private LocalDateTime createdAt;
        private List<String>  roles;
    }
}
