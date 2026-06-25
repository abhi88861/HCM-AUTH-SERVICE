package hcm.auth.repository;

import hcm.auth.entity.Permission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PermissionRepository extends JpaRepository<Permission, UUID> {

    /** Legacy accessor — delegates to {@link #findById(Object)}. */
    default Optional<Permission> findByUuid(UUID id) { return findById(id); }

    Optional<Permission> findByName(String name);

    // Get all permissions grouped by module — for permission picker UI
    List<Permission> findByModuleOrderByNameAsc(String module);

    // Get all permissions available for a given plan
    @Query("SELECT p FROM Permission p WHERE p.requiredPlan IN :plans ORDER BY p.module, p.name")
    List<Permission> findByPlans(@Param("plans") List<String> plans);

    // Get all permissions for a specific module
    List<Permission> findByModuleIn(List<String> modules);

    List<Permission> findAllByOrderByModuleAscNameAsc();
}
