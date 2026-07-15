package hcm.auth.security.rbac;

import hcm.auth.exception.PermissionDeniedException;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AOP aspect that enforces {@link RequirePermission} annotations.
 * Extracts permission claims from the JWT-populated {@link Authentication}
 * and rejects requests where required permissions are absent.
 *
 * <p>SUPER_ADMIN has implicit all-access (bypasses checks).</p>
 *
 * <p>Spec §A.14 / §A.15.</p>
 */
@Aspect
@Component
@Slf4j
public class PermissionCheckAspect {

    private static final String SUPER_ADMIN_AUTHORITY = "ROLE_SUPER_ADMIN";

    @Before("@annotation(requirePermission)")
    public void checkPermission(JoinPoint joinPoint, RequirePermission requirePermission) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new PermissionDeniedException("Authentication required");
        }

        Collection<? extends GrantedAuthority> authorities = authentication.getAuthorities();
        Set<String> grantedPermissions = authorities.stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        // SUPER_ADMIN has implicit all-access
        if (grantedPermissions.contains(SUPER_ADMIN_AUTHORITY)) {
            return;
        }

        String[] requiredPermissions = requirePermission.value();
        for (String required : requiredPermissions) {
            if (!grantedPermissions.contains(required)) {
                String methodName = ((MethodSignature) joinPoint.getSignature()).getMethod().getName();
                log.warn("Permission denied: {} required for {}, user has: {}",
                         required, methodName, grantedPermissions);
                throw new PermissionDeniedException(
                    "Missing required permission: " + required);
            }
        }
    }
}
