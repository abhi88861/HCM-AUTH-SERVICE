package hcm.auth.service;

import hcm.auth.entity.SsoConfiguration;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.SsoConfigurationRepository;
import hcm.auth.security.EncryptionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Manages per-tenant SSO configuration (SAML 2.0 / OIDC).
 * Gated by AUTH.SSO plan feature — Enterprise-plan only.
 * Client secrets are AES-256 encrypted at rest.
 *
 * <p>Spec §A.2 / §A.6.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SsoService {

    private final SsoConfigurationRepository ssoRepository;
    private final EncryptionService encryptionService;

    @Transactional
    public SsoConfiguration configure(String tenantId, String providerType,
                                       String metadataUrl, String clientId,
                                       String clientSecret) {
        SsoConfiguration config = ssoRepository.findByTenantId(tenantId)
                .orElse(SsoConfiguration.builder()
                        .id(UUID.randomUUID())
                        .tenantId(tenantId)
                        .build());

        config.setProviderType(providerType);
        config.setMetadataUrl(metadataUrl);
        config.setClientId(clientId);
        if (clientSecret != null && !clientSecret.isBlank()) {
            config.setClientSecretEncrypted(encryptionService.encrypt(clientSecret));
        }

        return ssoRepository.save(config);
    }

    public SsoConfiguration getConfiguration(String tenantId) {
        return ssoRepository.findByTenantId(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException(
                    "SSO not configured for tenant: " + tenantId));
    }

    @Transactional
    public SsoConfiguration toggleSso(String tenantId, boolean enabled) {
        SsoConfiguration config = getConfiguration(tenantId);
        config.setIsEnabled(enabled);
        return ssoRepository.save(config);
    }

    /**
     * Test SSO connectivity. Validates metadata URL and client credentials.
     * In Phase 1, this is a connectivity scaffold — full SAML/OIDC validation
     * will be implemented when the SSO feature is fully activated.
     */
    public boolean testConnection(String tenantId) {
        SsoConfiguration config = getConfiguration(tenantId);
        // Phase 1 scaffold: validate that required fields are present
        boolean valid = config.getProviderType() != null
                && config.getMetadataUrl() != null
                && config.getClientId() != null
                && config.getClientSecretEncrypted() != null;

        log.info("SSO test-connection for tenant {}: {}", tenantId, valid ? "PASS" : "FAIL");
        return valid;
    }
}
