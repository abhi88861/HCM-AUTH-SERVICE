package hcm.auth.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantRegistrationResponse {
    private String       tenantId;
    private String       orgName;
    private String       slug;
    private String       subdomain;        // acme
    private String       brandedUrl;       // https://acme.hcmplatform.com
    private String       schemaName;
    private String       adminEmail;
    private String       plan;
    private int          maxEmployees;
    private List<String> rolesAssigned;
    private LocalDateTime trialEndsAt;
    private String       razorpayCustomerId;
    private String       message;
}
