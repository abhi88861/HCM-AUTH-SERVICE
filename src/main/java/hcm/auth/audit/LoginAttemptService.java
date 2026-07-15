package hcm.auth.audit;

import hcm.auth.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class LoginAttemptService {

    private final LoginAttemptRepository repository;

    /**
     * Always writes a row, regardless of outcome. Each call runs in a fresh
     * transaction so a rolled-back parent (e.g. failed login) still keeps the
     * audit trail.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(
            String email,
            User.UserSide side,
            User user,
            boolean success,
            LoginAttempt.FailureReason reason,
            HttpServletRequest request) {

        try {
            repository.save(LoginAttempt.builder()
                    .userId(user != null ? user.getId() : null)
                    .user(user)
                    .email(email != null ? email : "—")
                    .side(side)
                    .success(success)
                    .failureReason(success ? LoginAttempt.FailureReason.OK : reason)
                    .ipAddress(extractIp(request))
                    .userAgent(truncate(request != null ? request.getHeader("User-Agent") : null, 500))
                    .build());
        } catch (Exception ex) {
            // Login auditing must never block sign-in itself.
            log.warn("Failed to record login attempt for {}: {}", email, ex.getMessage());
        }
    }

    public static String extractIp(HttpServletRequest request) {
        if (request == null) return null;
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        String real = request.getHeader("X-Real-IP");
        if (real != null && !real.isBlank()) return real.trim();
        return request.getRemoteAddr();
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
