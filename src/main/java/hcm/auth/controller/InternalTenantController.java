package hcm.auth.controller;

import hcm.auth.entity.Tenant;
import hcm.auth.exception.BadRequestException;
import hcm.auth.exception.ForbiddenException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import jakarta.validation.constraints.Min;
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
 * Service-to-service endpoints used by employee-service (and later other services)
 * to query/update tenant state. Caller's JWT must belong to the same tenant as
 * the one being queried (defence-in-depth).
 */
@RestController
@RequestMapping("/api/auth/internal/tenants")
@RequiredArgsConstructor
@Slf4j
public class InternalTenantController {

    private final TenantRepository tenantRepository;
    private final UserRepository   userRepository;

    /**
     * Sync the current employee count for trial-cap enforcement.
     * Called by employee-service after each onboard/terminate.
     */
    @PutMapping("/{tenantUuid}/employee-count")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_HR_ADMIN','ROLE_HR_EXECUTIVE')")
    @Transactional
    public ResponseEntity<Void> updateEmployeeCount(
            @PathVariable UUID tenantUuid,
            @RequestBody @Min(0) EmployeeCountRequest request,
            Authentication authentication) {

        ensureSameTenant(authentication, tenantUuid);
        Tenant tenant = tenantRepository.findByUuid(tenantUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantUuid));
        tenant.setEmployeeCount(request.count());
        return ResponseEntity.noContent().build();
    }

    /**
     * Read tenant capacity — used by employee-service to enforce trial caps before
     * accepting a new onboarding request.
     */
    @GetMapping("/{tenantUuid}/capacity")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, Object>> capacity(
            @PathVariable UUID tenantUuid,
            Authentication authentication) {

        ensureSameTenant(authentication, tenantUuid);
        Tenant tenant = tenantRepository.findByUuid(tenantUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantUuid));

        return ResponseEntity.ok(Map.of(
                "plan",          tenant.getPlan().name(),
                "status",        tenant.getStatus().name(),
                "employeeCount", tenant.getEmployeeCount(),
                "maxEmployees",  tenant.getMaxEmployees(),
                "available",     Math.max(0, tenant.getMaxEmployees() - tenant.getEmployeeCount())
        ));
    }

    private void ensureSameTenant(Authentication authentication, UUID requestedTenantUuid) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        var caller = userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Caller not found"));
        if (caller.getTenant() == null || !caller.getTenant().getUuid().equals(requestedTenantUuid)) {
            throw new ForbiddenException("Cross-tenant access denied");
        }
    }

    public record EmployeeCountRequest(@Min(0) int count) {}
}
