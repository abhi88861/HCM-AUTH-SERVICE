package hcm.auth.service;

import hcm.auth.dto.request.RbacDTOs.*;
import hcm.auth.dto.response.RbacResponseDTOs.*;

import java.util.UUID;

public interface RbacService {

    /**
     * Get all roles available to a tenant:
     * - System roles allowed by their plan
     * - Their own custom roles
     */
    TenantRolesResponse getRolesForTenant(UUID tenantId, String plan);

    /**
     * Get all permissions grouped by module.
     * Filtered by what is available for the tenant's plan.
     * Used by ORG_ADMIN to build permission picker UI.
     */
    PermissionsByModuleResponse getPermissionsForTenant(String plan);

    /**
     * Create a custom role for a tenant.
     * Only available on PROFESSIONAL and ENTERPRISE plans.
     * Tenant admin picks name + permissions from available list.
     */
    RoleDTO createCustomRole(UUID tenantId, String plan, CreateCustomRoleRequest request);

    /**
     * Update permissions of a custom role.
     * Only the tenant that owns the role can update it.
     * System roles cannot be modified.
     */
    RoleDTO updateRolePermissions(UUID roleUuid, UUID tenantId, UpdateRolePermissionsRequest request);

    /**
     * Update name/description of a custom role.
     */
    RoleDTO updateCustomRole(UUID roleUuid, UUID tenantId, UpdateCustomRoleRequest request);

    /**
     * Delete a custom role.
     * Cannot delete system roles.
     * Cannot delete if any user is assigned this role.
     */
    void deleteCustomRole(UUID roleUuid, UUID tenantId);

    /**
     * Get a single role with all its permissions.
     */
    RoleDTO getRoleDetails(UUID roleUuid, UUID tenantId);
}