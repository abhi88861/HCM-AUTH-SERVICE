package hcm.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.UUID;

/**
 * Internal request used by sibling services (e.g. employee-service) to create
 * a tenant login user when onboarding a new employee.
 *
 * The tenant the user belongs to is taken from the caller's JWT — the tenantUuid
 * in the body must match and exists only as a defence-in-depth check.
 */
@Data
public class CreateTenantUserRequest {

    @NotNull
    private UUID tenantUuid;

    @NotBlank @Email @Size(max = 255)
    private String email;

    @NotBlank @Size(max = 100) private String firstName;
    @NotBlank @Size(max = 100) private String lastName;
    @Size(max = 20)            private String phone;

    @NotBlank @Size(min = 8, max = 100)
    private String temporaryPassword;

    /** Auth-service role names — defaults to ["ROLE_EMPLOYEE"] if empty. */
    private List<String> roleNames;

    private boolean sendInviteEmail = true;
}
