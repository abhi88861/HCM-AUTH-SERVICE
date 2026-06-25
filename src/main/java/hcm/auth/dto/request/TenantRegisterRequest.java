package hcm.auth.dto.request;

import hcm.auth.entity.Tenant.SubscriptionPlan;
import jakarta.validation.constraints.*;
import lombok.Data;

@Data
public class TenantRegisterRequest {

    // ── Organization ─────────────────────────────────────────
    @NotBlank(message = "Organization name is required")
    @Size(min = 2, max = 200)
    private String orgName;

    @NotBlank(message = "Industry is required")
    private String industry;

    /**
     * Subdomain the tenant wants: tenant.hcmplatform.com
     * 3–63 chars, lowercase letters/digits/hyphens, no leading/trailing hyphen.
     */
    @NotBlank(message = "Subdomain is required")
    @Pattern(regexp = "^[a-z0-9]([a-z0-9-]{1,61}[a-z0-9])?$",
             message = "Subdomain must be 3-63 lowercase letters/digits/hyphens (no leading/trailing hyphen)")
    private String subdomain;

    private String country  = "IN";
    private String timezone = "Asia/Kolkata";

    // ── Admin user ───────────────────────────────────────────
    @NotBlank(message = "Admin first name is required")
    private String adminFirstName;

    @NotBlank(message = "Admin last name is required")
    private String adminLastName;

    @NotBlank(message = "Admin email is required")
    @Email(message = "Invalid email format")
    private String adminEmail;

    @NotBlank(message = "Admin password is required")
    @Size(min = 8, max = 100, message = "Password must be 8-100 characters")
    private String adminPassword;

    @Size(max = 20)
    private String adminPhone;

    // ── Plan (Trial by default; users can pick paid plan during trial) ──
    private SubscriptionPlan plan = SubscriptionPlan.TRIAL;

    // ── Payment method (Razorpay) ────────────────────────────
    /**
     * Token from Razorpay Checkout — captured on the frontend before this request.
     * Required: per the OTT model, no registration without a payment method on file.
     */
    @NotBlank(message = "Payment method is required to start your trial")
    private String razorpayPaymentMethodId;
}
