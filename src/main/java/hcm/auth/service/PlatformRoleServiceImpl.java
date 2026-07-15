package hcm.auth.service;

import hcm.auth.entity.Permission;
import hcm.auth.entity.PlatformRole;
import hcm.auth.exception.BadRequestException;
import hcm.auth.exception.DuplicateResourceException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.PermissionRepository;
import hcm.auth.repository.PlatformRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Manages platform-level roles (BILLING_ADMIN, SUPPORT_ADMIN, etc.).
 * Only SUPER_ADMIN can create/delete platform roles.
 *
 * <p>Spec §1.4 / §A.2.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PlatformRoleServiceImpl {

    private final PlatformRoleRepository roleRepository;
    private final PermissionRepository permissionRepository;

    public List<PlatformRole> listPlatformRoles() {
        return roleRepository.findAllByIsDeletedFalse();
    }

    public PlatformRole getPlatformRole(UUID id) {
        return roleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Platform role not found: " + id));
    }

    @Transactional
    public PlatformRole createPlatformRole(String code, String name, String description,
                                            Set<UUID> permissionIds) {
        if (roleRepository.existsByCode(code)) {
            throw new DuplicateResourceException("Platform role already exists: " + code);
        }

        PlatformRole role = PlatformRole.builder()
                .id(UUID.randomUUID())
                .code(code.toUpperCase())
                .name(name)
                .description(description)
                .isSystem(false) // system roles are seeded only
                .build();

        if (permissionIds != null) {
            for (UUID permId : permissionIds) {
                Permission perm = permissionRepository.findById(permId)
                        .orElseThrow(() -> new ResourceNotFoundException(
                            "Permission not found: " + permId));
                role.getPermissions().add(perm);
            }
        }

        PlatformRole saved = roleRepository.save(role);
        log.info("Platform role created: {} ({})", code, name);
        return saved;
    }

    @Transactional
    public void deletePlatformRole(UUID id) {
        PlatformRole role = getPlatformRole(id);
        if (role.getIsSystem()) {
            throw new BadRequestException("Cannot delete system platform role: " + role.getCode());
        }
        role.setIsDeleted(true);
        roleRepository.save(role);
        log.info("Platform role deleted: {}", role.getCode());
    }

    @Transactional
    public PlatformRole updatePermissions(UUID roleId, Set<UUID> permissionIds) {
        PlatformRole role = getPlatformRole(roleId);
        role.getPermissions().clear();

        for (UUID permId : permissionIds) {
            Permission perm = permissionRepository.findById(permId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                        "Permission not found: " + permId));
            role.getPermissions().add(perm);
        }

        return roleRepository.save(role);
    }
}
