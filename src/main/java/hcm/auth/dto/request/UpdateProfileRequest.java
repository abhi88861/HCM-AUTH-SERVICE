package hcm.auth.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Data;

/** PATCH /me — every field optional. */
@Data
public class UpdateProfileRequest {
    @Size(min = 1, max = 100) private String firstName;
    @Size(min = 1, max = 100) private String lastName;
    @Size(max = 20)           private String phone;
}
