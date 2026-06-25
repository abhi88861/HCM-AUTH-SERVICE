package hcm.auth.notification;

import hcm.auth.storage.StorageService;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Polls email_outbox, sends due rows, retries failures with exponential backoff.
 *
 * Idempotency: rows are claimed with FOR UPDATE SKIP LOCKED so multiple
 * instances can run in parallel without double-sending.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailOutboxScheduler {

    private final EmailOutboxRepository outboxRepository;
    private final JavaMailSender        mailSender;
    private final StorageService        storageService;
    private final S3Client              s3Client;
    private final NotificationProperties props;

    @Scheduled(fixedDelayString = "${notifications.outbox.poll-interval-ms:30000}")
    public void processOutbox() {
        List<EmailOutbox> due = claim();
        if (due.isEmpty()) return;
        log.debug("Processing {} outbox emails", due.size());
        for (EmailOutbox row : due) {
            attemptSend(row);
        }
    }

    @Transactional
    protected List<EmailOutbox> claim() {
        return outboxRepository.claimDue(LocalDateTime.now(), props.getOutbox().getBatchSize());
    }

    @Transactional
    protected void attemptSend(EmailOutbox row) {
        try {
            send(row);
            row.setEmailStatus(EmailOutbox.EmailStatus.SENT);
            row.setSentAt(LocalDateTime.now());
            row.setAttempts(row.getAttempts() + 1);
            row.setLastAttemptAt(LocalDateTime.now());
            row.setLastError(null);
            outboxRepository.save(row);
            log.info("Email sent [{}] to={}", row.getUuid(), row.getToAddress());
        } catch (Exception ex) {
            handleFailure(row, ex);
        }
    }

    private void send(EmailOutbox row) throws MessagingException, UnsupportedEncodingException {
        MimeMessage mime = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(
                mime, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, StandardCharsets.UTF_8.name());

        helper.setFrom(row.getFromAddress(),
                row.getFromName() != null ? row.getFromName() : row.getFromAddress());
        helper.setTo(row.getToAddress());
        if (row.getCcAddresses()  != null && !row.getCcAddresses().isBlank())
            helper.setCc(row.getCcAddresses().split("\\s*,\\s*"));
        if (row.getBccAddresses() != null && !row.getBccAddresses().isBlank())
            helper.setBcc(row.getBccAddresses().split("\\s*,\\s*"));
        if (row.getReplyTo() != null && !row.getReplyTo().isBlank())
            helper.setReplyTo(row.getReplyTo());

        helper.setSubject(row.getSubject());
        helper.setText(
                row.getBodyText() != null ? row.getBodyText() : "",
                row.getBodyHtml());

        // Inline tenant logo as cid:tenantLogo (referenced by layout.html)
        attachLogoIfPresent(helper, row.getLogoS3Key());
    }

    private void attachLogoIfPresent(MimeMessageHelper helper, String logoKey) {
        if (logoKey == null || logoKey.isBlank()) return;
        try (ResponseInputStream<GetObjectResponse> obj = s3Client.getObject(
                GetObjectRequest.builder().bucket(storageService.bucket()).key(logoKey).build())) {
            byte[] bytes = obj.readAllBytes();
            String contentType = obj.response().contentType() != null
                    ? obj.response().contentType()
                    : "image/png";
            helper.addInline("tenantLogo", new ByteArrayResource(bytes), contentType);
        } catch (Exception ex) {
            // Don't fail the whole email over a missing logo — just send without branding.
            log.warn("Skipping inline logo {} ({}): {}", logoKey, ex.getClass().getSimpleName(), ex.getMessage());
        }
    }

    private void handleFailure(EmailOutbox row, Exception ex) {
        int attempts = row.getAttempts() + 1;
        row.setAttempts(attempts);
        row.setLastAttemptAt(LocalDateTime.now());
        row.setLastError(truncate(ex.getMessage(), 4000));

        if (attempts >= row.getMaxAttempts()) {
            row.setEmailStatus(EmailOutbox.EmailStatus.FAILED);
            row.setNextAttemptAt(null);
            log.error("Email FAILED after {} attempts [{}] to={} err={}",
                    attempts, row.getUuid(), row.getToAddress(), ex.getMessage());
        } else {
            row.setEmailStatus(EmailOutbox.EmailStatus.RETRY);
            long backoff = (long) Math.pow(2, attempts - 1) * props.getOutbox().getRetryBaseSeconds();
            row.setNextAttemptAt(LocalDateTime.now().plusSeconds(backoff));
            log.warn("Email retry {}/{} in {}s [{}] err={}",
                    attempts, row.getMaxAttempts(), backoff, row.getUuid(), ex.getMessage());
        }
        outboxRepository.save(row);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
