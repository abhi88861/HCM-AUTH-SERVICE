package hcm.auth.service;

import hcm.auth.dto.response.AuthResponse;
import hcm.auth.entity.ImpersonationAudit;
import hcm.auth.entity.PlatformUser;
import hcm.auth.entity.User;
import hcm.auth.exception.PermissionDeniedException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.ImpersonationAuditRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.security.JtiRevocationStore;
import hcm.auth.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Issues short-lived (15 min) impersonation tokens for platform staff
 * to log in as a tenant user. Every session is written to the append-only
 * {@code impersonation_audit} table — mandatory, cannot be disabled.
 *
 * <p>Spec §A.2: Platform role with AUTH.IMPERSONATE_USER issues a
 * short-lived, clearly-scoped impersonation token.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ImpersonationService {

    private static final int IMPERSONATION_TTL_MINUTES = 15;

    private final ImpersonationAuditRepository auditRepository;
    private final UserRepository               userRepository;
    private final JwtTokenProvider             tokenProvider;
    private final JtiRevocationStore           jtiRevocationStore;

    /**
     * Create an impersonation session and return a short-lived token.
     */
    @Transactional
    public AuthResponse impersonate(PlatformUser impersonator, UUID targetUserId,
                                    String reason, String ipAddress) {
        if (reason == null || reason.isBlank()) {
            throw new PermissionDeniedException("Impersonation reason is mandatory");
        }

        User targetUser = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Target user not found: " + targetUserId));

        String jti = UUID.randomUUID().toString();

        ImpersonationAudit audit = ImpersonationAudit.builder()
                .impersonatorPlatformUserId(impersonator.getId())
                .targetUserId(targetUserId)
                .targetTenantId(targetUser.getTenantId())
                .reason(reason)
                .sessionTokenJti(jti)
                .startedAt(LocalDateTime.now())
                .ipAddress(ipAddress)
                .build();
        auditRepository.save(audit);

        log.info("Impersonation session started: {} → user {} (tenant {}), reason: {}",
                impersonator.getEmail(), targetUserId, targetUser.getTenantId(), reason);

        String accessToken = tokenProvider.generateImpersonationToken(
                targetUser, impersonator.getEmail(), jti, IMPERSONATION_TTL_MINUTES);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(IMPERSONATION_TTL_MINUTES * 60L)
                .build();
    }

    /**
     * End an active impersonation session by JTI. Idempotent — if no matching
     * open session exists (e.g. already ended, or JTI reuse attempt), quietly
     * no-ops rather than throwing.
     *
     * <p>Fixed: was previously {@code auditRepository.findAll().stream().filter(...)}
     * which O(N)-scanned the whole audit table. Now uses an indexed lookup.</p>
     */
    @Transactional
    public void endSession(String jti) {
        auditRepository.findBySessionTokenJtiAndEndedAtIsNull(jti)
                .ifPresent(audit -> {
                    LocalDateTime now = LocalDateTime.now();
                    audit.setEndedAt(now);
                    auditRepository.save(audit);

                    // Blacklist the still-live JWT for its remaining lifetime so
                    // any request bearing this jti is rejected until natural expiry.
                    LocalDateTime tokenExpiresAt = audit.getStartedAt() != null
                            ? audit.getStartedAt().plusMinutes(IMPERSONATION_TTL_MINUTES)
                            : now.plusMinutes(IMPERSONATION_TTL_MINUTES);
                    Duration remaining = Duration.between(now, tokenExpiresAt);
                    jtiRevocationStore.revoke(jti, remaining);

                    log.info("Impersonation session ended: jti={}", jti);
                });
    }
}