package hcm.auth.service;

import hcm.auth.entity.PlatformRole;
import hcm.auth.entity.PlatformUser;
import hcm.auth.exception.DuplicateResourceException;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.PlatformRoleRepository;
import hcm.auth.repository.PlatformUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

/**
 * Manages platform staff accounts (BILLING_ADMIN, SUPPORT_ADMIN, etc.).
 * Gated by AUTH.MANAGE_PLATFORM_USER permission.
 *
 * <p>Spec §A.2 / §1.4.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PlatformUserServiceImpl {

    private final PlatformUserRepository userRepository;
    private final PlatformRoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    public Page<PlatformUser> listPlatformUsers(Pageable pageable) {
        return userRepository.findAllByIsDeletedFalse(pageable);
    }

    public PlatformUser getPlatformUser(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Platform user not found: " + id));
    }

    @Transactional
    public PlatformUser createPlatformUser(String email, String firstName, String lastName,
                                            String password, Set<String> roleCodes,
                                            String createdBy) {
        if (userRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("Platform user already exists: " + email);
        }

        PlatformUser user = PlatformUser.builder()
                .id(UUID.randomUUID())
                .email(email)
                .firstName(firstName)
                .lastName(lastName)
                .passwordHash(passwordEncoder.encode(password))
                .status("ACTIVE")
                .isFirstLogin(true)
                .createdBy(createdBy)
                .build();

        if (roleCodes != null) {
            for (String code : roleCodes) {
                PlatformRole role = roleRepository.findByCode(code)
                        .orElseThrow(() -> new ResourceNotFoundException(
                            "Platform role not found: " + code));
                user.getRoles().add(role);
            }
        }

        PlatformUser saved = userRepository.save(user);
        log.info("Platform user created: {} with roles {}", email, roleCodes);
        return saved;
    }

    @Transactional
    public void deactivatePlatformUser(UUID id, String deletedBy) {
        PlatformUser user = getPlatformUser(id);
        user.setIsDeleted(true);
        user.setDeletedBy(deletedBy);
        user.setDeletedAt(LocalDateTime.now());
        user.setStatus("INACTIVE");
        userRepository.save(user);
        log.info("Platform user deactivated: {}", user.getEmail());
    }

    @Transactional
    public PlatformUser assignRole(UUID userId, String roleCode, String grantedBy) {
        PlatformUser user = getPlatformUser(userId);
        PlatformRole role = roleRepository.findByCode(roleCode)
                .orElseThrow(() -> new ResourceNotFoundException(
                    "Platform role not found: " + roleCode));
        user.getRoles().add(role);
        return userRepository.save(user);
    }

    @Transactional
    public PlatformUser removeRole(UUID userId, String roleCode) {
        PlatformUser user = getPlatformUser(userId);
        user.getRoles().removeIf(r -> r.getCode().equals(roleCode));
        return userRepository.save(user);
    }
}
