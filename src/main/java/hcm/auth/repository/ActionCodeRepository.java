package hcm.auth.repository;

import hcm.auth.entity.ActionCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ActionCodeRepository extends JpaRepository<ActionCode, UUID> {
    Optional<ActionCode> findByCode(String code);
    boolean existsByCode(String code);
}
