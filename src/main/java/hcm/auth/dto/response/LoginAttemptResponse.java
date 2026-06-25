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
public class LoginAttemptResponse {
    private UUID          id;
    private String        email;
    private boolean       success;
    private String        failureReason;
    private String        ipAddress;
    private String        userAgent;
    private LocalDateTime timestamp;
}
