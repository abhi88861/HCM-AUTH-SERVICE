package hcm.auth.audit;

/**
 * Stable string codes for audit actions. New entries must NEVER change existing
 * codes — auditors / dashboards rely on them.
 */
public enum AuditAction {

    // Auth
    LOGIN_SUCCESS,
    LOGIN_FAILED,
    MFA_VERIFIED,
    LOGOUT,
    LOGOUT_ALL_DEVICES,
    SESSION_REVOKED,
    REFRESH_REUSE_DETECTED,

    // Password
    PASSWORD_RESET_REQUESTED,
    PASSWORD_RESET_COMPLETED,
    PASSWORD_CHANGED,

    // MFA
    MFA_ENABLED,
    MFA_DISABLED,

    // Email
    EMAIL_VERIFIED,

    // Tenant lifecycle
    TENANT_REGISTERED,
    TENANT_SUSPENDED,
    TENANT_REACTIVATED,
    TENANT_CANCELLED,
    PLAN_CHANGED,

    // RBAC
    ROLE_CREATED,
    ROLE_UPDATED,
    ROLE_DELETED,
    ROLE_ASSIGNED,
    ROLE_REVOKED,
    PERMISSIONS_UPDATED,

    // User
    USER_CREATED,
    USER_STATUS_CHANGED,
    USER_DEACTIVATED,
    PROFILE_UPDATED
}
