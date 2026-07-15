package hcm.auth.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuthResponse {

    private String accessToken;

    @Builder.Default
    private String tokenType = "Bearer";

    private long   expiresIn;
    private UserInfo user;

    /**
     * Set to true when the password was correct but MFA OTP is required.
     * In that case accessToken is null and the client must call /mfa/verify.
     * Refresh token always lives in the httpOnly cookie now — never in this body.
     */
    private boolean mfaRequired;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class UserInfo {
        private UUID         id;
        private UUID         tenantId;
        private String       tenantName;
        private String       tenantSchema;
        private String       email;
        private String       fullName;
        private String       side;
        private List<String> roles;
        private List<String> permissions;
        private boolean      mfaEnabled;
        /**
         * True when the user must reset their password before proceeding —
         * either first-login (SRS §14) or password expired per tenant policy.
         * The frontend must route to /reset-password until this is false.
         */
        private boolean      passwordResetRequired;
    }
}
