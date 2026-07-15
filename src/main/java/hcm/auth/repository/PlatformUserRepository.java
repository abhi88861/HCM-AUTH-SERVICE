package hcm.auth.repository;

import hcm.auth.entity.PlatformUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlatformUserRepository extends JpaRepository<PlatformUser, UUID> {
    Optional<PlatformUser> findByEmailAndIsDeletedFalse(String email);
    Optional<PlatformUser> findByEmail(String email);
    boolean existsByEmail(String email);
    Page<PlatformUser> findAllByIsDeletedFalse(Pageable pageable);
}
