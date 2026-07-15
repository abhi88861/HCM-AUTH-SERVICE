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

    /** Lookup by canonical (module_code, action_code) pair — spec §7. */
    Optional<Permission> findByModuleCodeAndActionCode(String moduleCode, String actionCode);

    // Get all permissions grouped by module — for permission picker UI
    List<Permission> findByModuleCodeOrderByNameAsc(String moduleCode);

    // Get all permissions available for a given plan
    @Query("SELECT p FROM Permission p WHERE p.requiredPlan IN :plans ORDER BY p.moduleCode, p.name")
    List<Permission> findByPlans(@Param("plans") List<String> plans);

    // Get all permissions for a specific module
    List<Permission> findByModuleCodeIn(List<String> moduleCodes);

    List<Permission> findAllByOrderByModuleCodeAscNameAsc();
}
