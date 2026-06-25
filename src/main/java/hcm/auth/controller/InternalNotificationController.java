package hcm.auth.controller;

import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.exception.ForbiddenException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.notification.EmailRequest;
import hcm.auth.notification.EmailTemplate;
import hcm.auth.notification.NotificationService;
import hcm.auth.repository.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * Service-to-service: sibling services (e.g. employee-service) call this to
 * send tenant-branded emails through the central NotificationService.
 *
 * Branding (logo, name, color) is pulled from the CALLER's tenant — request
 * cannot impersonate another tenant.
 */
@RestController
@RequestMapping("/api/auth/internal/notifications")
@RequiredArgsConstructor
public class InternalNotificationController {

    private final NotificationService notificationService;
    private final UserRepository      userRepository;

    @PostMapping("/send")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, String>> send(
            @Valid @RequestBody InternalEmailRequest body,
            Authentication authentication) {

        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        User caller = userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Caller not found"));

        Tenant tenant = caller.getTenant();
        if (tenant == null) {
            throw new ForbiddenException("Caller is not a tenant user");
        }

        var enqueued = notificationService.enqueue(EmailRequest.builder()
                .template(body.getTemplate())
                .to(body.getTo())
                .cc(body.getCc())
                .bcc(body.getBcc())
                .replyTo(body.getReplyTo())
                .tenant(tenant)
                .variables(body.getVariables() != null ? body.getVariables() : Map.of())
                .subjectOverride(body.getSubjectOverride())
                .build());

        return ResponseEntity.accepted().body(Map.of(
                "id",     enqueued.getUuid().toString(),
                "status", enqueued.getStatus().name()
        ));
    }

    @Data
    public static class InternalEmailRequest {
        @NotNull
        private EmailTemplate template;

        @NotBlank
        @Email
        private String to;

        private String cc;
        private String bcc;
        private String replyTo;
        private String subjectOverride;
        private Map<String, Object> variables;
    }
}
