package hcm.auth.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-plan RBAC limits. Externalized from Java code so ops can adjust without
 * a redeploy (spec §6 externalization step — the durable target is billing's
 * {@code plan_features.limit_value} where {@code feature_code = AUTH.MAX_CUSTOM_ROLES}).
 *
 * <p>Configure via {@code application.properties}:</p>
 * <pre>
 * hcm.rbac.max-custom-roles.TRIAL=0
 * hcm.rbac.max-custom-roles.BASIC=0
 * hcm.rbac.max-custom-roles.PROFESSIONAL=5
 * hcm.rbac.max-custom-roles.ENTERPRISE=-1
 * </pre>
 *
 * <p>A limit of {@code -1} means unlimited.</p>
 */
@Configuration
@ConfigurationProperties(prefix = "hcm.rbac")
@Getter
@Setter
public class RbacPlanLimits {

    /** Per-plan cap on custom roles. Missing plan defaults to {@code 0} (deny). */
    private Map<String, Integer> maxCustomRoles = new HashMap<>();

    /**
     * Returns the configured limit for a plan (case-insensitive), or {@code 0}
     * if not configured. Handles Spring's relaxed-binding key normalization —
     * property keys may arrive as lowercase, uppercase, or kebab-case.
     */
    public int getLimitFor(String plan) {
        if (plan == null || plan.isBlank()) return 0;
        for (Map.Entry<String, Integer> entry : maxCustomRoles.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(plan)) {
                return entry.getValue() == null ? 0 : entry.getValue();
            }
        }
        return 0;
    }

    /** {@code true} when the configured limit is unlimited ({@code -1}). */
    public boolean isUnlimited(int limit) {
        return limit < 0;
    }
}
