package hcm.auth.controller;

import hcm.auth.audit.AuditAction;
import hcm.auth.audit.AuditService;
import hcm.auth.entity.User;
import hcm.auth.exception.ForbiddenException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.RefreshTokenRepository;
import hcm.auth.repository.UserRepository;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * Called by employee-service when an employee is terminated / resigned / reactivated.
 *   PATCH /api/auth/internal/users/{userUuid}/status
 *
 * Sets user.status and (on deactivation) revokes every refresh token so the user
 * is kicked off all devices immediately.
 */
@RestController
@RequestMapping("/api/auth/internal/users")
@RequiredArgsConstructor
@Slf4j
public class InternalUserStatusController {

    private final UserRepository         userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditService           auditService;

    @PatchMapping("/{userUuid}/status")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_HR_ADMIN','ROLE_HR_EXECUTIVE')")
    @Transactional
    public ResponseEntity<Map<String, Object>> updateStatus(
            @PathVariable UUID userUuid,
            @org.springframework.web.bind.annotation.RequestBody UpdateUserStatusRequest body,
            Authentication authentication) {

        User caller = userRepository.findByUuid(UUID.fromString(authentication.getPrincipal().toString()))
                .orElseThrow(() -> new ResourceNotFoundException("Caller not found"));

        User target = userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (caller.getTenant() == null || target.getTenant() == null
                || !caller.getTenant().getId().equals(target.getTenant().getId())) {
            throw new ForbiddenException("Cross-tenant user modification denied");
        }

        User.UserStatus previous = target.getUserStatus();
        target.setUserStatus(body.getStatus());

        // If we're deactivating, kill all refresh sessions so the user
        // is signed out on every device immediately.
        boolean inactive = body.getStatus() == User.UserStatus.INACTIVE
                || body.getStatus() == User.UserStatus.LOCKED;
        if (inactive) {
            refreshTokenRepository.revokeAllByUserId(target.getId());
        }

        auditService.log(
                inactive ? AuditAction.USER_DEACTIVATED : AuditAction.USER_STATUS_CHANGED,
                caller, "USER", target.getUuid().toString(),
                Map.of("from", previous.name(), "to", target.getUserStatus().name(),
                        "targetEmail", target.getEmail()));

        log.info("User status changed by {}: {} ({} → {})",
                caller.getEmail(), target.getEmail(), previous, target.getUserStatus());

        return ResponseEntity.ok(Map.of(
                "id",     target.getUuid(),
                "email",  target.getEmail(),
                "status", target.getUserStatus().name()));
    }

    @Data
    public static class UpdateUserStatusRequest {
        @NotNull
        private User.UserStatus status;
    }
}
