package hcm.auth.billing;

import hcm.auth.entity.Tenant.SubscriptionPlan;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

@Data
@Configuration
@ConfigurationProperties(prefix = "razorpay")
public class RazorpayProperties {
    /** When false, RazorpayService runs in stub mode (no network calls). */
    private boolean enabled       = false;
    private String  keyId;
    private String  keySecret;
    private String  webhookSecret;
    private int     trialDays     = 30;
    private String  planBasic;
    private String  planProfessional;
    private String  planEnterprise;

    public String planIdFor(SubscriptionPlan plan) {
        return Map.of(
                SubscriptionPlan.BASIC,        planBasic        != null ? planBasic        : "",
                SubscriptionPlan.PROFESSIONAL, planProfessional != null ? planProfessional : "",
                SubscriptionPlan.ENTERPRISE,   planEnterprise   != null ? planEnterprise   : ""
        ).getOrDefault(plan, "");
    }
}
