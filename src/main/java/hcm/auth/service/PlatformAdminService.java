package hcm.auth.service;

import hcm.auth.billing.TenantLifecycleService;
import hcm.auth.dto.response.PlatformStatsResponse;
import hcm.auth.dto.response.TenantSummaryResponse;
import hcm.auth.entity.Tenant;
import hcm.auth.entity.User;
import hcm.auth.exception.ResourceNotFoundException;
import hcm.auth.repository.TenantRepository;
import hcm.auth.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Cross-tenant read-only dashboard for the platform SUPER_ADMIN.
 * Strict scope: no per-tenant employee/salary data — that would require schema-switching.
 * Returns aggregates from hcm.tenants only.
 */
@Service
@RequiredArgsConstructor
public class PlatformAdminService {

    private final TenantRepository       tenantRepository;
    private final UserRepository         userRepository;
    private final TenantLifecycleService lifecycleService;

    @Value("${platform.base-domain:hcmplatform.com}")
    private String baseDomain;

    public Page<TenantSummaryResponse> listTenants(
            Tenant.TenantStatus status, String search, Pageable pageable) {
        Specification<Tenant> spec = buildSpec(status, search);
        return tenantRepository.findAll(spec, pageable).map(this::toSummary);
    }

    private Specification<Tenant> buildSpec(Tenant.TenantStatus status, String search) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("tenantStatus"), status));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.toLowerCase() + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("name")),      pattern),
                    cb.like(cb.lower(root.get("email")),     pattern),
                    cb.like(cb.lower(root.get("subdomain")), pattern)
                ));
            }
            return predicates.isEmpty() ? cb.conjunction()
                                        : cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    public TenantSummaryResponse getTenant(UUID tenantId) {
        return toSummary(tenantRepository.findByUuid(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId)));
    }

    public PlatformStatsResponse stats() {
        LocalDateTime sevenDaysFromNow = LocalDateTime.now().plusDays(7);
        long trial    = tenantRepository.countByStatus(Tenant.TenantStatus.TRIAL);
        long active   = tenantRepository.countByStatus(Tenant.TenantStatus.ACTIVE);
        long pastDue  = tenantRepository.countByStatus(Tenant.TenantStatus.PAST_DUE);
        long susp     = tenantRepository.countByStatus(Tenant.TenantStatus.SUSPENDED);
        long cancel   = tenantRepository.countByStatus(Tenant.TenantStatus.CANCELLED);

        long expiringSoon = tenantRepository.findAll().stream()
                .filter(t -> t.getTenantStatus() == Tenant.TenantStatus.TRIAL
                          && t.getTrialEndsAt() != null
                          && t.getTrialEndsAt().isBefore(sevenDaysFromNow))
                .count();

        return PlatformStatsResponse.builder()
                .totalTenants(trial + active + pastDue + susp + cancel)
                .trialTenants(trial)
                .activeTenants(active)
                .pastDueTenants(pastDue)
                .suspendedTenants(susp)
                .cancelledTenants(cancel)
                .expiringInNext7Days(expiringSoon)
                .build();
    }

    @Transactional
    public TenantSummaryResponse setStatus(UUID tenantId, Tenant.TenantStatus newStatus, UUID actorUserUuid) {
        Tenant t = tenantRepository.findByUuid(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId));
        User actor = actorUserUuid != null
                ? userRepository.findByUuid(actorUserUuid).orElse(null)
                : null;
        lifecycleService.changeStatus(t, newStatus, "Super-admin action", actor);
        return toSummary(t);
    }

    private TenantSummaryResponse toSummary(Tenant t) {
        return TenantSummaryResponse.builder()
                .id(t.getUuid().toString())
                .name(t.getName())
                .slug(t.getSlug())
                .subdomain(t.getSubdomain())
                .brandedUrl(t.getSubdomain() != null
                        ? "https://" + t.getSubdomain() + "." + baseDomain : null)
                .email(t.getEmail())
                .status(t.getTenantStatus().name())
                .plan(t.getPlan().name())
                .employeeCount(t.getEmployeeCount())
                .maxEmployees(t.getMaxEmployees())
                .trialEndsAt(t.getTrialEndsAt())
                .paidUntil(t.getPaidUntil())
                .paymentMethodStatus(t.getPaymentMethodStatus() != null ? t.getPaymentMethodStatus().name() : null)
                .createdAt(t.getCreatedAt())
                .build();
    }
}
