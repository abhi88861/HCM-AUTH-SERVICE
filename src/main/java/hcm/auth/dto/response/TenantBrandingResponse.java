package hcm.auth.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Public — returned by the login page to render tenant-specific branding
 * (logo, name, primary color) on the email/password form.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TenantBrandingResponse {
    private String orgName;
    private String subdomain;
    private String logoUrl;        // pre-signed S3/MinIO URL (15-min TTL)
    private String primaryColor;
    private String supportEmail;
}
