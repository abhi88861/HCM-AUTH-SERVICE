package hcm.auth.event.payload;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Auth-side mirror of {@code hcm.employee.platform.event.payload.EmployeeCreatedPayload}.
 * Kept in sync with the producer record — Jackson deserialises by field name,
 * so the shape (field names + types + order for record parameter list) must
 * match exactly.
 *
 * <p>Auth-service handler in {@code AuthKafkaConsumers} + {@code EmployeeUserProvisioner}
 * uses this to create a login user idempotently for each imported / auto-hired
 * employee.</p>
 */
public record EmployeeCreatedPayload(
        UUID employeeUuid,
        String companyEmployeeId,
        UUID branchId,
        UUID departmentId,
        UUID designationId,
        UUID reportingManagerId,

        String firstName,
        String lastName,
        String workEmail,
        String mobileNumber,

        LocalDate joiningDate,
        String employmentType,
        String workMode,

        BigDecimal annualCtc,

        String createdVia,     // MANUAL, BULK_IMPORT, AUTO_HIRE
        String createdBy,

        String temporaryPassword,
        Boolean sendWelcomeEmail,
        List<String> roleCodes,
        String companyCode
) {
    public EmployeeCreatedPayload {
        if (sendWelcomeEmail == null) sendWelcomeEmail = Boolean.TRUE;
    }
}
