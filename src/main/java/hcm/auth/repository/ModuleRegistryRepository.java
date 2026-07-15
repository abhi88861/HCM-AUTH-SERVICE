package hcm.auth.repository;

import hcm.auth.entity.ModuleRegistry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ModuleRegistryRepository extends JpaRepository<ModuleRegistry, String> {
    boolean existsByModuleCode(String moduleCode);
}
