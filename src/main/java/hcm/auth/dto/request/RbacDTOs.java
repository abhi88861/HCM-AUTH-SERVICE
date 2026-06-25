package hcm.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.UUID;

// ── Create Custom Role Request ────────────────────────────────
public class RbacDTOs {

    @Data
    public static class CreateCustomRoleRequest {
        @NotBlank(message = "Role name is required")
        @Size(min = 2, max = 100, message = "Role name must be 2-100 characters")
        private String name;

        @Size(max = 200)
        private String description;

        // UUIDs of permissions to assign to this custom role
        @NotEmpty(message = "At least one permission is required")
        private List<UUID> permissionIds;
    }

    @Data
    public static class UpdateRolePermissionsRequest {
        // Full replacement of permissions for a role
        @NotEmpty(message = "Permission list cannot be empty")
        private List<UUID> permissionIds;
    }

    @Data
    public static class UpdateCustomRoleRequest {
        @Size(min = 2, max = 100)
        private String name;

        @Size(max = 200)
        private String description;

        private List<UUID> permissionIds;
    }
}