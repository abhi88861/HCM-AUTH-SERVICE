package hcm.auth.service;

import hcm.auth.dto.response.TenantBrandingResponse;
import hcm.auth.entity.Tenant;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.TenantRepository;
import hcm.auth.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
@Slf4j
public class TenantBrandingService {

    private final TenantRepository tenantRepository;
    private final StorageService   storageService;

    @Transactional
    public String uploadLogo(Tenant tenant, MultipartFile logo) {
        String oldKey = tenant.getLogoUrl();
        String newKey = storageService.uploadTenantLogo(tenant.getSlug(), logo);
        tenant.setLogoUrl(newKey);
        tenantRepository.save(tenant);
        // delete the previous logo only after the new one is in place
        if (oldKey != null && !oldKey.equals(newKey)) {
            storageService.delete(oldKey);
        }
        return storageService.presignedGetUrl(newKey);
    }

    @Transactional
    public TenantBrandingResponse updateBranding(Tenant tenant, String primaryColor, String supportEmail) {
        if (primaryColor != null) tenant.setPrimaryColor(primaryColor);
        if (supportEmail != null) tenant.setSupportEmail(supportEmail);
        tenantRepository.save(tenant);
        return toBrandingResponse(tenant);
    }

    /**
     * Public endpoint: given a subdomain, return enough info to render the
     * branded login page (logo, org name, color).
     */
    public TenantBrandingResponse getPublicBrandingBySubdomain(String subdomain) {
        Tenant tenant = tenantRepository.findBySubdomain(subdomain.toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Organization not found: " + subdomain));
        return toBrandingResponse(tenant);
    }

    public TenantBrandingResponse toBrandingResponse(Tenant t) {
        return TenantBrandingResponse.builder()
                .orgName(t.getName())
                .subdomain(t.getSubdomain())
                .logoUrl(t.getLogoUrl() != null ? storageService.presignedGetUrl(t.getLogoUrl()) : null)
                .primaryColor(t.getPrimaryColor())
                .supportEmail(t.getSupportEmail())
                .build();
    }
}
