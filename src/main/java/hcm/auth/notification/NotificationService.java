package hcm.auth.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import hcm.auth.entity.Tenant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.util.HashMap;
import java.util.Map;

/**
 * The single entry point for sending any email on the platform.
 *
 * Pipeline:
 *   1. Caller builds an EmailRequest (template + recipient + variables [+ tenant]).
 *   2. We merge tenant.* and platform.* variables into the model.
 *   3. Render subject + HTML body via Thymeleaf NOW (capture the exact bytes we promise to send).
 *   4. Persist to email_outbox with status=QUEUED.
 *   5. EmailOutboxScheduler picks it up, sends via SMTP, updates status.
 *
 * Why render at enqueue rather than at send:
 *   - The template file or tenant logo may change between enqueue and send;
 *     rendering at enqueue freezes the contract.
 *   - Retries don't re-render — they replay the same bytes.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final EmailOutboxRepository outboxRepository;
    private final SpringTemplateEngine  templateEngine;
    private final NotificationProperties props;
    private final ObjectMapper           objectMapper;

    @Value("${platform.product-name:HCM Platform}")
    private String platformName;

    @Value("${platform.base-domain:hcmplatform.com}")
    private String platformBaseDomain;

    @Value("${platform.support-email:support@hcmplatform.com}")
    private String platformSupportEmail;

    @Transactional
    public EmailOutbox enqueue(EmailRequest request) {

        Map<String, Object> vars = buildModel(request);
        String subject = renderSubject(request, vars);
        String html    = renderHtml(request.getTemplate(), vars);

        EmailOutbox row = EmailOutbox.builder()
                .tenant(request.getTenant())
                .toAddress(request.getTo())
                .ccAddresses(request.getCc())
                .bccAddresses(request.getBcc())
                .replyTo(request.getReplyTo())
                .fromAddress(props.getFromAddress())
                .fromName(deriveFromName(request))
                .templateName(request.getTemplate().name())
                .subject(subject)
                .bodyHtml(html)
                .variablesJson(toJsonSafe(request.getVariables()))
                .logoS3Key(request.getTenant() != null ? request.getTenant().getLogoUrl() : null)
                .emailStatus(EmailOutbox.EmailStatus.QUEUED)
                .maxAttempts(props.getOutbox().getMaxAttempts())
                .build();

        EmailOutbox saved = outboxRepository.save(row);
        log.info("Email queued [{}] template={} to={}", saved.getUuid(),
                request.getTemplate(), request.getTo());
        return saved;
    }

    // ── rendering ───────────────────────────────────────────

    private String renderSubject(EmailRequest request, Map<String, Object> vars) {
        if (request.getSubjectOverride() != null && !request.getSubjectOverride().isBlank()) {
            return request.getSubjectOverride();
        }
        String brandName = request.getTenant() != null
                ? request.getTenant().getName()
                : platformName;
        return String.format(request.getTemplate().subjectFormat(), brandName);
    }

    private String renderHtml(EmailTemplate template, Map<String, Object> vars) {
        Context ctx = new Context();
        ctx.setVariables(vars);
        ctx.setVariable("body", template.templateFile());
        return templateEngine.process("email/layout", ctx);
    }

    /**
     * Build the final model passed to Thymeleaf:
     *   caller variables  +  tenant.* (branding)  +  platform.*
     */
    private Map<String, Object> buildModel(EmailRequest request) {
        Map<String, Object> model = new HashMap<>();
        if (request.getVariables() != null) model.putAll(request.getVariables());

        Tenant tenant = request.getTenant();
        model.put("tenant",        tenant);
        model.put("hasLogo",       tenant != null && tenant.getLogoUrl() != null);
        model.put("platformName",  platformName);
        model.put("supportEmail",  tenant != null && tenant.getSupportEmail() != null
                ? tenant.getSupportEmail()
                : platformSupportEmail);
        model.put("brandedUrl", tenant != null && tenant.getSubdomain() != null
                ? "https://" + tenant.getSubdomain() + "." + platformBaseDomain
                : "https://" + platformBaseDomain);
        return model;
    }

    private String deriveFromName(EmailRequest request) {
        if (request.getTenant() != null && request.getTenant().getName() != null) {
            return request.getTenant().getName() + " via " + platformName;
        }
        return props.getFromName();
    }

    private String toJsonSafe(Map<String, Object> vars) {
        try {
            // Strip non-serialisable objects to avoid Jackson blowups on Tenant entity, etc.
            Map<String, Object> safe = new HashMap<>();
            if (vars != null) {
                vars.forEach((k, v) -> {
                    if (v == null || v instanceof CharSequence || v instanceof Number
                            || v instanceof Boolean || v instanceof java.time.temporal.Temporal) {
                        safe.put(k, v);
                    }
                });
            }
            return objectMapper.writeValueAsString(safe);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
