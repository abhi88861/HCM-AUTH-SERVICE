package hcm.auth.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

/**
 * Lightweight API every place in the codebase can use without depending
 * directly on the listener / repo. Auto-fills IP + UA from the current
 * HTTP request when possible.
 *
 *   auditService.log(AuditAction.PASSWORD_CHANGED, user, Map.of("by", "self"));
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private final ApplicationEventPublisher publisher;
    private final ObjectMapper              objectMapper;

    public void log(AuditEvent event) {
        publisher.publishEvent(autoFill(event));
    }

    /** Convenience builder for the common "user did X" case. */
    public void log(AuditAction action, hcm.auth.entity.User user, Map<String, ?> metadata) {
        log(AuditEvent.builder()
                .action(action)
                .user(user)
                .actorEmail(user != null ? user.getEmail() : null)
                .tenant(user != null ? user.getTenant() : null)
                .metadata(metadata)
                .build());
    }

    public void log(AuditAction action,
                    hcm.auth.entity.User user,
                    String resourceType,
                    String resourceId,
                    Map<String, ?> metadata) {
        log(AuditEvent.builder()
                .action(action)
                .user(user)
                .actorEmail(user != null ? user.getEmail() : null)
                .tenant(user != null ? user.getTenant() : null)
                .resourceType(resourceType)
                .resourceId(resourceId)
                .metadata(metadata)
                .build());
    }

    /** Used by the listener — also exposed so tests can pre-serialize. */
    public String toJson(Map<String, ?> metadata) {
        if (metadata == null || metadata.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException ex) {
            log.warn("Could not serialize audit metadata: {}", ex.getMessage());
            return null;
        }
    }

    private AuditEvent autoFill(AuditEvent in) {
        if (in.getIpAddress() != null && in.getUserAgent() != null) return in;
        HttpServletRequest request = currentRequest();
        if (request == null) return in;
        if (in.getIpAddress() == null) in.setIpAddress(extractIp(request));
        if (in.getUserAgent() == null) {
            String ua = request.getHeader("User-Agent");
            in.setUserAgent(ua != null && ua.length() > 500 ? ua.substring(0, 500) : ua);
        }
        return in;
    }

    private HttpServletRequest currentRequest() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? null : attrs.getRequest();
    }

    private static String extractIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        String real = request.getHeader("X-Real-IP");
        if (real != null && !real.isBlank()) return real.trim();
        return request.getRemoteAddr();
    }
}
