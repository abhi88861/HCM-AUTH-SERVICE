package hcm.auth.config;

import hcm.auth.entity.Tenant.SubscriptionPlan;

import java.util.List;
import java.util.Map;

/**
 * Defines which roles are available for each subscription plan.
 *
 * TRIAL        → 2 roles   (basic access only)
 * BASIC        → 3 roles   (+ HR Executive)
 * PROFESSIONAL → 7 roles   (+ HR Admin, Payroll, Manager, Recruiter)
 * ENTERPRISE   → all roles (+ Finance Admin)
 *
 * These roles come from hcm.roles (shared table seeded by V2 migration).
 * When ORG_ADMIN adds an employee, they can assign any role from this list.
 */
public class PlanRoleConfig {

    public static final Map<SubscriptionPlan, List<String>> PLAN_ROLES = Map.of(

        SubscriptionPlan.TRIAL, List.of(
            "ROLE_ORG_ADMIN",
            "ROLE_EMPLOYEE"
        ),

        SubscriptionPlan.BASIC, List.of(
            "ROLE_ORG_ADMIN",
            "ROLE_HR_EXECUTIVE",
            "ROLE_EMPLOYEE"
        ),

        SubscriptionPlan.PROFESSIONAL, List.of(
            "ROLE_ORG_ADMIN",
            "ROLE_HR_ADMIN",
            "ROLE_HR_EXECUTIVE",
            "ROLE_PAYROLL_ADMIN",
            "ROLE_MANAGER",
            "ROLE_RECRUITER",
            "ROLE_EMPLOYEE"
        ),

        SubscriptionPlan.ENTERPRISE, List.of(
            "ROLE_ORG_ADMIN",
            "ROLE_HR_ADMIN",
            "ROLE_HR_EXECUTIVE",
            "ROLE_PAYROLL_ADMIN",
            "ROLE_FINANCE_ADMIN",
            "ROLE_MANAGER",
            "ROLE_RECRUITER",
            "ROLE_EMPLOYEE"
        )
    );

    public static final Map<SubscriptionPlan, Integer> PLAN_MAX_EMPLOYEES = Map.of(
        SubscriptionPlan.TRIAL,        10,
        SubscriptionPlan.BASIC,        50,
        SubscriptionPlan.PROFESSIONAL, 500,
        SubscriptionPlan.ENTERPRISE,   Integer.MAX_VALUE
    );

    public static final int TRIAL_DAYS = 14;

    public static List<String> getRolesForPlan(SubscriptionPlan plan) {
        return PLAN_ROLES.getOrDefault(plan, PLAN_ROLES.get(SubscriptionPlan.TRIAL));
    }

    public static int getMaxEmployeesForPlan(SubscriptionPlan plan) {
        return PLAN_MAX_EMPLOYEES.getOrDefault(plan, 10);
    }
}