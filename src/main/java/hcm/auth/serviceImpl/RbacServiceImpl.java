package hcm.auth.serviceImpl;

import hcm.auth.config.RbacPlanLimits;
import hcm.auth.dto.request.RbacDTOs.*;
import hcm.auth.dto.response.RbacResponseDTOs.*;
import hcm.auth.entity.Permission;
import hcm.auth.entity.Role;
import hcm.auth.exception.*;
import hcm.auth.repository.PermissionRepository;
import hcm.auth.repository.RoleRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.service.RbacService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class RbacServiceImpl implements RbacService {

    private final RoleRepository       roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRepository       userRepository;
    private final RbacPlanLimits       planLimits;

    // ─────────────────────────────────────────────────────────
    // GET ALL ROLES FOR TENANT
    // ─────────────────────────────────────────────────────────
    @Override
    public TenantRolesResponse getRolesForTenant(UUID tenantId, String plan) {

        // Spec §7: all system role templates are visible to every tenant.
        // Whether a tenant user with a given role can actually exercise a
        // permission is enforced at the permission-check layer, gated by the
        // tenant's plan_features (billing owns that catalog).
        List<Role> systemRoles = roleRepository.findBySystemTrue();

        // Get this tenant's custom roles
        List<Role> customRoles = roleRepository.findByTenantIdAndSystemFalse(tenantId);

        int customRoleLimit = planLimits.getLimitFor(plan);

        return TenantRolesResponse.builder()
                .systemRoles(systemRoles.stream().map(this::toRoleDTO).collect(Collectors.toList()))
                .customRoles(customRoles.stream().map(this::toRoleDTO).collect(Collectors.toList()))
                .plan(plan)
                .customRolesAllowed(planLimits.isUnlimited(customRoleLimit) ? -1 : customRoleLimit)
                .customRolesUsed(customRoles.size())
                .build();
    }

    // ─────────────────────────────────────────────────────────
    // GET PERMISSIONS FOR TENANT (grouped by module)
    // ─────────────────────────────────────────────────────────
    @Override
    public PermissionsByModuleResponse getPermissionsForTenant(String plan) {

        // Get plans at or below this tier to filter permissions
        List<String> availablePlans = getPlansUpTo(plan);

        List<Permission> permissions = permissionRepository.findByPlans(availablePlans);

        // Group by module
        Map<String, List<PermissionDTO>> grouped = permissions.stream()
                .collect(Collectors.groupingBy(
                        Permission::getModuleCode,
                        TreeMap::new,
                        Collectors.mapping(this::toPermissionDTO, Collectors.toList())
                ));

        return PermissionsByModuleResponse.builder()
                .modules(grouped)
                .totalPermissions(permissions.size())
                .plan(plan)
                .build();
    }

    // ─────────────────────────────────────────────────────────
    // CREATE CUSTOM ROLE
    // ─────────────────────────────────────────────────────────
    @Override
    @Transactional
    public RoleDTO createCustomRole(UUID tenantId, String plan, CreateCustomRoleRequest request) {

        // Guard 1 — plan must allow custom roles
        int limit = planLimits.getLimitFor(plan);
        if (limit == 0) {
            throw new BadRequestException(
                    "Custom roles are not available on " + plan + " plan. Upgrade to PROFESSIONAL or ENTERPRISE.");
        }

        // Guard 2 — check custom role limit
        List<Role> existing = roleRepository.findByTenantIdAndSystemFalse(tenantId);
        if (!planLimits.isUnlimited(limit) && existing.size() >= limit) {
            throw new BadRequestException(
                    "Custom role limit reached for " + plan + " plan (" + limit + " roles). Upgrade to ENTERPRISE for unlimited.");
        }

        // Guard 3 — name must be unique for this tenant
        if (roleRepository.existsByNameAndTenantId(request.getName(), tenantId)) {
            throw new DuplicateResourceException(
                    "A role named '" + request.getName() + "' already exists for your organization.");
        }

        // Resolve permissions from UUIDs
        Set<Permission> permissions = resolvePermissions(request.getPermissionIds(), plan);

        // Create custom role.
        // NOT NULL DB constraint on roles.code — auto-derive from name so tenant
        // admins never have to think about the machine identifier. Unique per
        // tenant via uq_roles_tenant_fk_code.
        Role role = Role.builder()
                .name(request.getName())
                .code(deriveCustomRoleCode(request.getName(), tenantId))
                .description(request.getDescription())
                .system(false)
                .tenantFk(tenantId)
                .permissions(permissions)
                .build();

        role = roleRepository.save(role);
        log.info("Custom role created: '{}' (code={}) for tenantId: {}",
                role.getName(), role.getCode(), tenantId);

        return toRoleDTO(role);
    }

    // ─────────────────────────────────────────────────────────
    // UPDATE ROLE PERMISSIONS
    // ─────────────────────────────────────────────────────────
    @Override
    @Transactional
    public RoleDTO updateRolePermissions(UUID roleUuid, UUID tenantId, UpdateRolePermissionsRequest request) {

        Role role = getRoleForTenant(roleUuid, tenantId);

        // Resolve and replace all permissions
        String plan = getTenantPlan(tenantId);
        Set<Permission> permissions = resolvePermissions(request.getPermissionIds(), plan);

        role.setPermissions(permissions);
        role = roleRepository.save(role);

        log.info("Permissions updated for role '{}' (tenantId: {})", role.getName(), tenantId);
        return toRoleDTO(role);
    }

    // ─────────────────────────────────────────────────────────
    // UPDATE CUSTOM ROLE (name/description/permissions)
    // ─────────────────────────────────────────────────────────
    @Override
    @Transactional
    public RoleDTO updateCustomRole(UUID roleUuid, UUID tenantId, UpdateCustomRoleRequest request) {

        Role role = getRoleForTenant(roleUuid, tenantId);

        if (request.getName() != null && !request.getName().equals(role.getName())) {
            if (roleRepository.existsByNameAndTenantId(request.getName(), tenantId)) {
                throw new DuplicateResourceException("Role name '" + request.getName() + "' already exists.");
            }
            role.setName(request.getName());
        }

        if (request.getDescription() != null) {
            role.setDescription(request.getDescription());
        }

        if (request.getPermissionIds() != null && !request.getPermissionIds().isEmpty()) {
            String plan = getTenantPlan(tenantId);
            role.setPermissions(resolvePermissions(request.getPermissionIds(), plan));
        }

        role = roleRepository.save(role);
        log.info("Custom role updated: '{}' (tenantId: {})", role.getName(), tenantId);
        return toRoleDTO(role);
    }

    // ─────────────────────────────────────────────────────────
    // DELETE CUSTOM ROLE
    // ─────────────────────────────────────────────────────────
    @Override
    @Transactional
    public void deleteCustomRole(UUID roleUuid, UUID tenantId) {

        Role role = getRoleForTenant(roleUuid, tenantId);

        // Check if any users have this role assigned
        // (UserRepository query — if users are assigned, cannot delete)
        long usersWithRole = userRepository.countByRoleUuid(roleUuid);
        if (usersWithRole > 0) {
            throw new BadRequestException(
                    "Cannot delete role '" + role.getName() + "' — " + usersWithRole
                    + " user(s) are assigned this role. Reassign them first.");
        }

        roleRepository.delete(role);
        log.info("Custom role deleted: '{}' (tenantId: {})", role.getName(), tenantId);
    }

    // ─────────────────────────────────────────────────────────
    // GET ROLE DETAILS
    // ─────────────────────────────────────────────────────────
    @Override
    public RoleDTO getRoleDetails(UUID roleUuid, UUID tenantId) {
        Role role = roleRepository.findByUuid(roleUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleUuid));

        // For custom roles — verify tenant ownership
        if (!role.isSystem() && !Objects.equals(role.getTenantFk(), tenantId)) {
            throw new ForbiddenException("You do not have access to this role.");
        }

        return toRoleDTO(role);
    }

    // ─────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────

    private Role getRoleForTenant(UUID roleUuid, UUID tenantId) {
        Role role = roleRepository.findByUuid(roleUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found"));

        if (role.isSystem()) {
            throw new BadRequestException(
                    "System roles cannot be modified. Only custom roles can be edited.");
        }

        if (!Objects.equals(role.getTenantFk(), tenantId)) {
            throw new ForbiddenException("You do not have permission to modify this role.");
        }

        return role;
    }

    private Set<Permission> resolvePermissions(List<UUID> permissionIds, String plan) {
        List<String> availablePlans = getPlansUpTo(plan);
        Set<Permission> permissions = new HashSet<>();

        for (UUID permUuid : permissionIds) {
            Permission perm = permissionRepository.findByUuid(permUuid)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Permission not found: " + permUuid));

            // Verify this permission is available for the tenant's plan
            if (!availablePlans.contains(perm.getRequiredPlan())) {
                throw new BadRequestException(
                        "Permission '" + perm.getDisplayName() + "' requires " + perm.getRequiredPlan()
                        + " plan. Your current plan is " + plan + ".");
            }

            permissions.add(perm);
        }

        return permissions;
    }

    private String getTenantPlan(UUID tenantId) {
        return userRepository.findTenantPlanByTenantId(tenantId)
                .orElse("TRIAL");
    }

    // Returns all plan tiers at or below the given plan
    private List<String> getPlansUpTo(String plan) {
        List<String> allPlans = List.of("TRIAL", "BASIC", "PROFESSIONAL", "ENTERPRISE");
        int idx = allPlans.indexOf(plan.toUpperCase());
        if (idx < 0) return List.of("TRIAL");
        return allPlans.subList(0, idx + 1);
    }

    /**
     * Derive a stable, uppercase, underscore-separated identifier from a role
     * name. If the base slug collides with any existing tenant role code we
     * append a numeric suffix. Ensures the NOT NULL uq_roles_tenant_fk_code
     * constraint is always satisfied.
     */
    private String deriveCustomRoleCode(String name, UUID tenantId) {
        String base = name == null ? "ROLE" : name.trim().toUpperCase()
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (base.isEmpty()) base = "ROLE";
        if (base.length() > 90) base = base.substring(0, 90);

        String candidate = base;
        int suffix = 1;
        while (roleRepository.findByCodeAndTenantFk(candidate, tenantId).isPresent()
                || roleRepository.findByCode(candidate).filter(Role::isSystem).isPresent()) {
            suffix++;
            candidate = base + "_" + suffix;
        }
        return candidate;
    }

    private RoleDTO toRoleDTO(Role role) {
        List<PermissionDTO> permDTOs = role.getPermissions().stream()
                .map(this::toPermissionDTO)
                .sorted(Comparator.comparing(PermissionDTO::getModule)
                        .thenComparing(PermissionDTO::getName))
                .collect(Collectors.toList());

        return RoleDTO.builder()
                .id(role.getUuid())
                .name(role.getName())
                .code(role.getCode())
                .description(role.getDescription())
                .system(role.isSystem())
                .custom(!role.isSystem())
                .permissions(permDTOs)
                .permissionCount(permDTOs.size())
                .build();
    }

    private PermissionDTO toPermissionDTO(Permission perm) {
        return PermissionDTO.builder()
                .id(perm.getUuid())
                .name(perm.getName())
                .module(perm.getModuleCode())
                .action(perm.getActionCode())
                .displayName(perm.getDisplayName())
                .description(perm.getDescription())
                .requiredPlan(perm.getRequiredPlan())
                .build();
    }
}