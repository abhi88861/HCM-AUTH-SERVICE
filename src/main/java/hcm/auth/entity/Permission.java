package hcm.auth.entity;

import hcm.auth.commons.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/**
 * Permission row — seeded by the platform; not user-creatable (spec §7).
 *
 * <p>Spec §7 mandates system-level rows uniquely identified by
 * {@code (module_code, action_code)}. Business name is stored in
 * {@link #name} for display / logging purposes and follows the
 * {@code MODULE.ACTION} convention (e.g. {@code EMPLOYEE.VIEW},
 * {@code PAYROLL.RUN}).</p>
 */
@Entity
@Table(
    name = "permissions",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_permissions_module_action",
        columnNames = {"module_code", "action_code"}
    )
)
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class Permission extends BaseEntity {

    /** Display / business name — spec §7 example: "View Employee". */
    @Column(nullable = false, length = 200)
    private String name;

    /** Module grouping (spec §7 module codes: EMPLOYEE, RECRUITMENT, …). */
    @Column(name = "module_code", nullable = false, length = 100)
    private String moduleCode;

    /** Action verb (spec §7 action codes: VIEW, CREATE, RUN, APPROVE, …). */
    @Column(name = "action_code", nullable = false, length = 100)
    @Builder.Default
    private String actionCode = "VIEW";

    @Column(length = 500)
    private String description;

    /** TRUE = platform-seeded, cannot be deleted. Spec §A.4. */
    @Column(name = "is_system")
    @Builder.Default
    private Boolean isSystem = true;

    /** Whether this permission is currently active. Spec §A.4. */
    @Column(name = "is_active")
    @Builder.Default
    private Boolean isActive = true;

    /** Display label shown in UI permission picker (extension for UX). */
    @Column(name = "display_name", length = 200)
    private String displayName;

    /**
     * Minimum plan required to use this permission (spec §7 permission-to-plan
     * gating). Long-term this maps to billing's plan_features catalog; for now
     * it's the auth-side truth source and is actively consumed by RbacServiceImpl.
     */
    @Column(name = "required_plan", length = 30)
    @Builder.Default
    private String requiredPlan = "TRIAL";

    /** Convenience formatter: MODULE.ACTION (spec §7 permission name form). */
    @Transient
    public String getCode() {
        return moduleCode + "." + actionCode;
    }

    /** Legacy accessor — delegates to {@link hcm.auth.commons.entity.BaseEntity#getId()}. */
    public java.util.UUID getUuid() { return getId(); }
}
