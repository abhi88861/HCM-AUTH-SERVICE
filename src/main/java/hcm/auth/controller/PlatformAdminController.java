package hcm.auth.controller;

import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.PlatformStatsResponse;
import hcm.auth.dto.response.TenantSummaryResponse;
import hcm.auth.entity.Tenant;
import hcm.auth.service.PlatformAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * SUPER_ADMIN-only dashboard for managing all tenants on the platform.
 * Read mostly; status mutations are deliberate.
 */
@RestController
@RequestMapping("/api/auth/platform/admin/tenants")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','ROLE_PRODUCT_MANAGER')")
public class PlatformAdminController {

    private final PlatformAdminService platformAdminService;

    @GetMapping
    public ResponseEntity<ApiResponse<Page<TenantSummaryResponse>>> list(
            @RequestParam(required = false) Tenant.TenantStatus status,
            @RequestParam(required = false) String search,
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                "Tenants fetched", platformAdminService.listTenants(status, search, pageable)));
    }

    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<PlatformStatsResponse>> stats() {
        return ResponseEntity.ok(ApiResponse.success(
                "Platform stats", platformAdminService.stats()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<TenantSummaryResponse>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                "Tenant fetched", platformAdminService.getTenant(id)));
    }

    /** Only SUPER_ADMIN can change a tenant's status (suspend, reactivate, cancel). */
    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('ROLE_SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<TenantSummaryResponse>> setStatus(
            @PathVariable UUID id,
            @RequestBody StatusChangeRequest request,
            org.springframework.security.core.Authentication authentication) {
        UUID actor = UUID.fromString(authentication.getPrincipal().toString());
        return ResponseEntity.ok(ApiResponse.success(
                "Status updated", platformAdminService.setStatus(id, request.status(), actor)));
    }

    public record StatusChangeRequest(Tenant.TenantStatus status) {}
}
