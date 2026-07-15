package hcm.auth.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class RbacResponseDTOs {

    // ── Single Permission ─────────────────────────────────────
    @Data @Builder
    public static class PermissionDTO {
        private UUID   id;
        private String name;
        private String module;
        private String action;
        private String displayName;
        private String description;
        private String requiredPlan;
    }

    // ── Single Role ───────────────────────────────────────────
    @Data @Builder
    public static class RoleDTO {
        private UUID             id;
        private String           name;
        private String           code;
        private String           description;
        private boolean          system;       // true = system role, false = custom
        private boolean          custom;       // convenience inverse of system
        private List<PermissionDTO> permissions;
        private int              permissionCount;
    }

    // ── Roles list for a tenant ───────────────────────────────
    @Data @Builder
    public static class TenantRolesResponse {
        private List<RoleDTO> systemRoles;    // platform-defined, cannot edit
        private List<RoleDTO> customRoles;    // tenant-created, fully editable
        private String        plan;
        private int           customRolesAllowed; // based on plan
        private int           customRolesUsed;
    }

    // ── Permissions grouped by module — for picker UI ─────────
    @Data @Builder
    public static class PermissionsByModuleResponse {
        // Key = module name (EMPLOYEE, ATTENDANCE, etc.)
        // Value = list of permissions in that module
        private Map<String, List<PermissionDTO>> modules;
        private int totalPermissions;
        private String plan;
    }
}