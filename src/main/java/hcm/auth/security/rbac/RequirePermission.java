package hcm.auth.security.rbac;

import java.lang.annotation.*;

/**
 * Method-level annotation enforcing dynamic RBAC permissions.
 * The value is a permission code in {@code MODULE.ACTION} format
 * (e.g., {@code AUTH.CREATE_USER}, {@code BILLING.VIEW_INVOICE}).
 *
 * <p>Enforced by {@link PermissionCheckAspect} against the JWT's
 * permissions claim at runtime.</p>
 *
 * <p>Spec §A.6 / §A.14 / §B.15.</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequirePermission {

    /**
     * One or more permission codes required.
     * If multiple are specified, ALL must be present (AND logic).
     */
    String[] value();
}
