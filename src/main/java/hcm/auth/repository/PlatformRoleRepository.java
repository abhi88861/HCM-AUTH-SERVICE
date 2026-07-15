package hcm.auth.repository;

import hcm.auth.entity.PlatformRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlatformRoleRepository extends JpaRepository<PlatformRole, UUID> {
    Optional<PlatformRole> findByCode(String code);
    boolean existsByCode(String code);
    List<PlatformRole> findAllByIsDeletedFalse();
}
