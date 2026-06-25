package hcm.auth.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogResponse {
    private UUID          id;
    private String        action;
    private String        userId;
    private String        email;
    private String        tenantId;
    private String        details;
    private String        ipAddress;
    private LocalDateTime timestamp;
}
