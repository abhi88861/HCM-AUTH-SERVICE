package hcm.auth.repository;

import hcm.auth.entity.MfaCredentials;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface MfaCredentialsRepository extends JpaRepository<MfaCredentials, UUID> {
    Optional<MfaCredentials> findByUserId(UUID userId);
    boolean existsByUserId(UUID userId);
    void deleteByUserId(UUID userId);
}
