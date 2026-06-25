package hcm.auth.entity;

import hcm.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/**
 * Permission row — seeded by the platform; not user-creatable.
 *
 * <p>Naming convention: MODULE_ACTION. Examples: EMPLOYEE_VIEW, PAYROLL_RUN.</p>
 */
@Entity
@Table(name = "permissions")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class Permission extends BaseEntity {

    /** e.g. "EMPLOYEE_VIEW", "PAYROLL_RUN". */
    @Column(unique = true, nullable = false, length = 100)
    private String name;

    /** Module grouping for UI display: EMPLOYEE / ATTENDANCE / LEAVE / PAYROLL / ... */
    @Column(nullable = false, length = 50)
    private String module;

    /** Action verb — VIEW / CREATE / EDIT / DELETE / APPROVE / EXPORT / MANAGE. */
    @Column(nullable = false, length = 20)
    @Builder.Default
    private String action = "VIEW";

    @Column(length = 200)
    private String description;

    /** Display label shown in UI permission picker. */
    @Column(name = "display_name", length = 100)
    private String displayName;

    /** Minimum plan required to use this permission. */
    @Column(name = "required_plan", length = 30)
    @Builder.Default
    private String requiredPlan = "TRIAL";

    /** Legacy accessor — delegates to {@link hcm.common.entity.BaseEntity#getId()}. */
    public java.util.UUID getUuid() { return getId(); }

    public enum PermissionModule {
        EMPLOYEE, ATTENDANCE, LEAVE, PAYROLL,
        RECRUITMENT, PERFORMANCE, REPORTS,
        SETTINGS, DEPARTMENTS, ORGANIZATION
    }
}
