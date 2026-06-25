package hcm.auth.audit;

import hcm.auth.dto.response.ApiResponse;
import hcm.auth.entity.Tenant;
import hcm.auth.repository.TenantRepository;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Cross-tenant audit log search — restricted to platform admins.
 * Tenant admins reading their own org's logs is a Phase 2 feature
 * (would need a separate filter by tenant from JWT).
 */
@RestController
@RequestMapping("/api/auth/platform/admin/audit-logs")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','ROLE_PRODUCT_MANAGER')")
public class AuditLogController {

    private final AuditLogRepository auditLogRepository;
    private final TenantRepository   tenantRepository;

    @GetMapping
    public ResponseEntity<ApiResponse<Page<AuditLogResponse>>> list(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) String search,
            Pageable pageable) {

        UUID tenantPk = tenantId == null ? null
                : tenantRepository.findById(tenantId).map(Tenant::getId).orElse(null);

        Page<AuditLogResponse> page = auditLogRepository
                .search(tenantPk, action, search, pageable)
                .map(AuditLogController::toResponse);

        return ResponseEntity.ok(ApiResponse.success("Audit logs", page));
    }

    private static AuditLogResponse toResponse(AuditLog log) {
        return AuditLogResponse.builder()
                .id(log.getUuid())
                .createdAt(log.getCreatedAt())
                .action(log.getAction().name())
                .actorEmail(log.getActorEmail())
                .tenantId(log.getTenant() != null ? log.getTenant().getUuid() : null)
                .tenantName(log.getTenant() != null ? log.getTenant().getName() : null)
                .resourceType(log.getResourceType())
                .resourceId(log.getResourceId())
                .ipAddress(log.getIpAddress())
                .userAgent(log.getUserAgent())
                .metadataJson(log.getMetadataJson())
                .build();
    }

    @Data
    @Builder
    @AllArgsConstructor
    public static class AuditLogResponse {
        private UUID    id;
        private LocalDateTime createdAt;
        private String  action;
        private String  actorEmail;
        private UUID    tenantId;
        private String  tenantName;
        private String  resourceType;
        private String  resourceId;
        private String  ipAddress;
        private String  userAgent;
        private String  metadataJson;
    }
}
