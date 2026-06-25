package hcm.auth.controller;

import hcm.auth.dto.response.ApiResponse;
import hcm.auth.dto.response.TenantBrandingResponse;
import hcm.auth.entity.Tenant;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import hcm.auth.service.TenantBrandingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth/tenant/branding")
@RequiredArgsConstructor
public class TenantBrandingController {

    private final TenantBrandingService brandingService;
    private final UserRepository        userRepository;
    private final TenantRepository      tenantRepository;

    /**
     * Public — used by the login page on {subdomain}.hcmplatform.com to render
     * the tenant's logo + name before the user has logged in.
     */
    @GetMapping("/public/{subdomain}")
    public ResponseEntity<ApiResponse<TenantBrandingResponse>> getPublicBranding(
            @PathVariable String subdomain) {
        return ResponseEntity.ok(ApiResponse.success(
                "Branding fetched",
                brandingService.getPublicBrandingBySubdomain(subdomain)));
    }

    /**
     * Upload (or replace) the tenant logo. ORG_ADMIN only.
     */
    @PostMapping(value = "/logo", consumes = "multipart/form-data")
    @PreAuthorize("hasAuthority('ROLE_ORG_ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadLogo(
            @RequestParam("file") MultipartFile file,
            Authentication authentication) {

        Tenant tenant = currentTenant(authentication);
        String url = brandingService.uploadLogo(tenant, file);
        return ResponseEntity.ok(ApiResponse.success("Logo updated", Map.of("logoUrl", url)));
    }

    /**
     * Update colour + support email branding. ORG_ADMIN only.
     */
    @PutMapping
    @PreAuthorize("hasAuthority('ROLE_ORG_ADMIN')")
    public ResponseEntity<ApiResponse<TenantBrandingResponse>> updateBranding(
            @RequestBody UpdateBrandingRequest request,
            Authentication authentication) {

        Tenant tenant = currentTenant(authentication);
        return ResponseEntity.ok(ApiResponse.success(
                "Branding updated",
                brandingService.updateBranding(tenant, request.primaryColor(), request.supportEmail())));
    }

    private Tenant currentTenant(Authentication authentication) {
        UUID userUuid = UUID.fromString(authentication.getPrincipal().toString());
        return userRepository.findByUuid(userUuid)
                .map(u -> u.getTenant())
                .orElseThrow(() -> new ResourceNotFoundException("Caller is not a tenant user"));
    }

    public record UpdateBrandingRequest(String primaryColor, String supportEmail) {}
}
