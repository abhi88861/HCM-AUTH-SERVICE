package hcm.auth.notification;

import hcm.auth.entity.Tenant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * What callers hand to NotificationService.enqueue(...).
 * Variables are merged with tenant branding (logo, name, color, supportEmail)
 * before being passed to Thymeleaf.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailRequest {

    /** Required — the template to render. */
    private EmailTemplate template;

    /** Required — the recipient. */
    private String to;

    private String cc;
    private String bcc;
    private String replyTo;

    /**
     * Optional tenant — used for branding (logo, name, color) and audit
     * (which tenant did this email belong to). null for platform-wide emails.
     */
    private Tenant tenant;

    /** Template variables. NotificationService injects tenant.* and platform.* automatically. */
    @Builder.Default
    private Map<String, Object> variables = Map.of();

    /**
     * Optional override of the auto-generated subject. The default is built
     * from EmailTemplate.subjectFormat() using the tenant/platform name.
     */
    private String subjectOverride;
}
