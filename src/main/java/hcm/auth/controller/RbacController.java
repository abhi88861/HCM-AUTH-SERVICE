package hcm.auth.controller;

import hcm.auth.dto.request.RbacDTOs.*;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.RbacResponseDTOs.*;
import hcm.auth.entity.User;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.UserRepository;
import hcm.auth.service.RbacService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * ╔══════════════════════════════════════════════════════╗
 * ║  RBAC — Roles & Permissions Management              ║
 * ║  Base URL: /api/auth/tenant/rbac                    ║
 * ║                                                     ║
 * ║  Who can call:                                      ║
 * ║    GET  endpoints → ORG_ADMIN, HR_ADMIN             ║
 * ║    POST/PUT/DELETE → ORG_ADMIN only                 ║
 * ╚══════════════════════════════════════════════════════╝
 */
@RestController
@RequestMapping("/api/auth/tenant/rbac")
@RequiredArgsConstructor
public class RbacController {

    private final RbacService    rbacService;
    private final UserRepository userRepository;

    // ─────────────────────────────────────────────────────────
    // GET /api/auth/tenant/rbac/roles
    //
    // Get all roles available to this tenant:
    // - System roles (based on their subscription plan)
    // - Their own custom roles
    //
    // Response:
    // {
    //   "systemRoles": [...],
    //   "customRoles": [...],
    //   "plan": "PROFESSIONAL",
    //   "customRolesAllowed": 5,
    //   "customRolesUsed": 2
    // }
    // ─────────────────────────────────────────────────────────
    @GetMapping("/roles")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_HR_ADMIN')")
    public ResponseEntity<ApiResponse<TenantRolesResponse>> getRoles(Authentication authentication) {

        User user = getCurrentUser(authentication);
        TenantRolesResponse response = rbacService.getRolesForTenant(
                user.getTenantFk(),
                user.getTenant().getPlan().name());

        return ResponseEntity.ok(ApiResponse.success("Roles fetched successfully", response));
    }

    // ─────────────────────────────────────────────────────────
    // GET /api/auth/tenant/rbac/permissions
    //
    // Get all permissions grouped by module — for permission picker.
    // ORG_ADMIN uses this to build the permission selection UI
    // when creating/editing a custom role.
    //
    // Response:
    // {
    //   "modules": {
    //     "EMPLOYEE":   [{ id, name, action, displayName }, ...],
    //     "ATTENDANCE": [...],
    //     "PAYROLL":    [...]
    //   },
    //   "totalPermissions": 30
    // }
    // ─────────────────────────────────────────────────────────
    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('ROLE_ORG_ADMIN')")
    public ResponseEntity<ApiResponse<PermissionsByModuleResponse>> getPermissions(
            Authentication authentication) {

        User user = getCurrentUser(authentication);
        PermissionsByModuleResponse response = rbacService.getPermissionsForTenant(
                user.getTenant().getPlan().name());

        return ResponseEntity.ok(ApiResponse.success("Permissions fetched", response));
    }

    // ─────────────────────────────────────────────────────────
    // POST /api/auth/tenant/rbac/roles
    //
    // Create a custom role for this tenant.
    // Available on PROFESSIONAL and ENTERPRISE plans only.
    //
    // Request:
    // {
    //   "name": "Senior Payroll Analyst",
    //   "description": "Full payroll access with reporting",
    //   "permissionIds": ["uuid1", "uuid2", "uuid3"]
    // }
    // ─────────────────────────────────────────────────────────
    @PostMapping("/roles")
    @PreAuthorize("hasAuthority('ROLE_ORG_ADMIN')")
    public ResponseEntity<ApiResponse<RoleDTO>> createCustomRole(
            @Valid @RequestBody CreateCustomRoleRequest request,
            Authentication authentication) {

        User user = getCurrentUser(authentication);
        RoleDTO role = rbacService.createCustomRole(
                user.getTenantFk(),
                user.getTenant().getPlan().name(),
                request);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Custom role created successfully", role));
    }

    // ─────────────────────────────────────────────────────────
    // GET /api/auth/tenant/rbac/roles/{roleId}
    //
    // Get details of a single role with all its permissions.
    // ─────────────────────────────────────────────────────────
    @GetMapping("/roles/{roleId}")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_HR_ADMIN')")
    public ResponseEntity<ApiResponse<RoleDTO>> getRoleDetails(
            @PathVariable UUID roleId,
            Authentication authentication) {

        User user = getCurrentUser(authentication);
        RoleDTO role = rbacService.getRoleDetails(roleId, user.getTenantFk());

        return ResponseEntity.ok(ApiResponse.success("Role fetched", role));
    }

    // ─────────────────────────────────────────────────────────
    // PUT /api/auth/tenant/rbac/roles/{roleId}
    //
    // Update a custom role (name, description, permissions).
    // System roles cannot be modified.
    //
    // Request:
    // {
    //   "name": "Updated Role Name",         (optional)
    //   "description": "New description",    (optional)
    //   "permissionIds": ["uuid1", "uuid2"]  (optional — replaces all)
    // }
    // ─────────────────────────────────────────────────────────
    @PutMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('ROLE_ORG_ADMIN')")
    public ResponseEntity<ApiResponse<RoleDTO>> updateCustomRole(
            @PathVariable UUID roleId,
            @Valid @RequestBody UpdateCustomRoleRequest request,
            Authentication authentication) {

        User user = getCurrentUser(authentication);
        RoleDTO role = rbacService.updateCustomRole(roleId, user.getTenantFk(), request);

        return ResponseEntity.ok(ApiResponse.success("Role updated successfully", role));
    }

    // ─────────────────────────────────────────────────────────
    // PUT /api/auth/tenant/rbac/roles/{roleId}/permissions
    //
    // Replace all permissions of a role.
    // Works for both system and custom roles.
    //
    // Request: { "permissionIds": ["uuid1", "uuid2", "uuid3"] }
    // ─────────────────────────────────────────────────────────
    @PutMapping("/roles/{roleId}/permissions")
    @PreAuthorize("hasAuthority('ROLE_ORG_ADMIN')")
    public ResponseEntity<ApiResponse<RoleDTO>> updateRolePermissions(
            @PathVariable UUID roleId,
            @Valid @RequestBody UpdateRolePermissionsRequest request,
            Authentication authentication) {

        User user = getCurrentUser(authentication);
        RoleDTO role = rbacService.updateRolePermissions(roleId, user.getTenantFk(), request);

        return ResponseEntity.ok(ApiResponse.success("Permissions updated", role));
    }

    // ─────────────────────────────────────────────────────────
    // DELETE /api/auth/tenant/rbac/roles/{roleId}
    //
    // Delete a custom role.
    // Will fail if any users are assigned this role.
    // System roles cannot be deleted.
    // ─────────────────────────────────────────────────────────
    @DeleteMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('ROLE_ORG_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteCustomRole(
            @PathVariable UUID roleId,
            Authentication authentication) {

        User user = getCurrentUser(authentication);
        rbacService.deleteCustomRole(roleId, user.getTenantFk());

        return ResponseEntity.ok(ApiResponse.success("Role deleted successfully"));
    }

    // ─────────────────────────────────────────────────────────
    // HELPER
    // ─────────────────────────────────────────────────────────
    private User getCurrentUser(Authentication authentication) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}