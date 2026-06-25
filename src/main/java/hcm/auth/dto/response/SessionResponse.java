package hcm.auth.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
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
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SessionResponse {
    private UUID    id;                    // RefreshToken.uuid
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
    private LocalDateTime lastUsedAt;      // null today — populated when we start tracking
    private String  userAgent;             // null today — populated when we start tracking
    private String  ipAddress;             // null today — populated when we start tracking
    private boolean current;               // best-effort: most recent non-revoked token
}
