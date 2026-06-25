package hcm.auth.controller;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditLog;
import hcm.auth.audit.AuditLogRepository;
import hcm.auth.audit.LoginAttempt;
import hcm.auth.audit.LoginAttemptRepository;
import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.AuditLogResponse;
import hcm.auth.dto.response.LoginAttemptResponse;
import hcm.auth.entity.User;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Tenant-scoped audit log endpoints for ORG_ADMIN / HR_MANAGER.
 * Returns only logs belonging to the authenticated user's tenant.
 */
@RestController
@RequestMapping("/api/auth/audit")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_HR_MANAGER','ROLE_SUPER_ADMIN')")
public class AuditController {

    private final AuditLogRepository     auditLogRepository;
    private final LoginAttemptRepository  loginAttemptRepository;
    private final UserRepository          userRepository;

    /**
     * GET /api/auth/audit/logs
     * Paginated audit logs filtered by action, userId, date range.
     * Only returns logs scoped to the caller's tenant.
     */
    @GetMapping("/logs")
    public ResponseEntity<ApiResponse<Page<AuditLogResponse>>> logs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {

        User caller = getCurrentUser(authentication);
        UUID tenantPk = caller.getTenantFk();

        AuditAction auditAction = null;
        if (action != null && !action.isBlank()) {
            try {
                auditAction = AuditAction.valueOf(action);
            } catch (IllegalArgumentException ignored) {
                // Invalid action filter — return empty results
            }
        }

        String search = null;
        if (userId != null && !userId.isBlank()) {
            search = userId;
        }

        LocalDateTime fromDate = from != null && !from.isBlank()
                ? LocalDate.parse(from).atStartOfDay()
                : null;
        LocalDateTime toDate = to != null && !to.isBlank()
                ? LocalDate.parse(to).atTime(LocalTime.MAX)
                : null;

        Pageable pageable = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<AuditLogResponse> result = auditLogRepository
                .searchWithDates(tenantPk, auditAction, search, fromDate, toDate, pageable)
                .map(AuditController::toResponse);

        return ResponseEntity.ok(ApiResponse.success("Audit logs", result));
    }

    /**
     * GET /api/auth/audit/login-attempts
     * Login attempt history for the tenant, filtered by date range.
     */
    @GetMapping("/login-attempts")
    public ResponseEntity<ApiResponse<Page<LoginAttemptResponse>>> loginAttempts(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {

        User caller = getCurrentUser(authentication);
        UUID tenantPk = caller.getTenantFk();

        LocalDateTime fromDate = from != null && !from.isBlank()
                ? LocalDate.parse(from).atStartOfDay()
                : null;
        LocalDateTime toDate = to != null && !to.isBlank()
                ? LocalDate.parse(to).atTime(LocalTime.MAX)
                : null;

        Pageable pageable = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<LoginAttemptResponse> result = loginAttemptRepository
                .searchByTenant(tenantPk, fromDate, toDate, pageable)
                .map(AuditController::toLoginAttemptResponse);

        return ResponseEntity.ok(ApiResponse.success("Login attempts", result));
    }

    // ─── Mapping helpers ────────────────────────────────────

    private static AuditLogResponse toResponse(AuditLog log) {
        return AuditLogResponse.builder()
                .id(log.getUuid())
                .action(log.getAction().name())
                .userId(log.getUser() != null ? log.getUser().getUuid().toString() : null)
                .email(log.getActorEmail())
                .tenantId(log.getTenant() != null ? log.getTenant().getUuid().toString() : null)
                .details(log.getMetadataJson())
                .ipAddress(log.getIpAddress())
                .timestamp(log.getCreatedAt())
                .build();
    }

    private static LoginAttemptResponse toLoginAttemptResponse(LoginAttempt attempt) {
        return LoginAttemptResponse.builder()
                .id(attempt.getUuid())
                .email(attempt.getEmail())
                .success(attempt.isSuccess())
                .failureReason(attempt.getFailureReason() != null ? attempt.getFailureReason().name() : null)
                .ipAddress(attempt.getIpAddress())
                .userAgent(attempt.getUserAgent())
                .timestamp(attempt.getCreatedAt())
                .build();
    }

    private User getCurrentUser(Authentication authentication) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
