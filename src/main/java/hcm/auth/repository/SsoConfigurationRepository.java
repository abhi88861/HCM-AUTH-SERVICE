package hcm.auth.repository;

import hcm.auth.entity.SsoConfiguration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SsoConfigurationRepository extends JpaRepository<SsoConfiguration, UUID> {
    Optional<SsoConfiguration> findByTenantId(String tenantId);
    boolean existsByTenantId(String tenantId);
}
