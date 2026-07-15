package hcm.auth.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantRegistrationResponse {
    /** Tenant's system UUID (from {@code tenants.id}). */
    private UUID          tenantId;
    private String        orgName;
    private String        slug;
    private String        subdomain;         // acme
    private String        brandedUrl;        // https://acme.hcmplatform.com
    private String        schemaName;
    private UUID          adminUserId;
    private String        adminEmail;
    private String        plan;
    private String        tenantStatus;
    private int           maxEmployees;
    private List<String>  rolesAssigned;
    private LocalDateTime trialEndsAt;
    /** Retained for backward compat with older frontend; billing owns Razorpay. */
    private String        razorpayCustomerId;
    private String        message;
}
