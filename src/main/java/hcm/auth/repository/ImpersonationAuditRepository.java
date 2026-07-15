package hcm.auth.repository;

import hcm.auth.entity.ImpersonationAudit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Impersonation audit rows. Every super-admin impersonation start/end is
 * recorded here — this table is queried both operationally (find the
 * currently-open session for a JTI) and for compliance reporting.
 */
@Repository
public interface ImpersonationAuditRepository extends JpaRepository<ImpersonationAudit, UUID> {

    Page<ImpersonationAudit> findAllByOrderByStartedAtDesc(Pageable pageable);

    List<ImpersonationAudit> findByImpersonatorPlatformUserIdOrderByStartedAtDesc(UUID impersonatorId);

    List<ImpersonationAudit> findByEndedAtIsNull();

    /**
     * Fetch the (at most one) still-open session for a given JWT id.
     * Replaces a former {@code findAll().stream().filter(...)} anti-pattern.
     */
    Optional<ImpersonationAudit> findBySessionTokenJtiAndEndedAtIsNull(String sessionTokenJti);
}