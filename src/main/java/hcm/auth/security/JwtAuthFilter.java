package hcm.auth.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtTokenProvider   jwtTokenProvider;
    private final JtiRevocationStore jtiRevocationStore;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        try {
            String token = extractToken(request);

            if (StringUtils.hasText(token)) {
                try {
                    if (jwtTokenProvider.validateToken(token)) {
                        String jti = jwtTokenProvider.getJtiFromToken(token);
                        if (jtiRevocationStore.isRevoked(jti)) {
                            log.warn("Rejected revoked JWT (jti={})", jti);
                            SecurityContextHolder.clearContext();
                        } else {
                            authenticate(request, token);
                        }
                    }
                } catch (JwtException ex) {
                    log.warn("JWT validation failed: {}", ex.getMessage());
                    SecurityContextHolder.clearContext();
                }
            }

            filterChain.doFilter(request, response);
        } finally {
            // Always clear ThreadLocal — pooled threads otherwise leak tenant context
            TenantContextHolder.clear();
        }
    }

    private void authenticate(HttpServletRequest request, String token) {
        String userUuid    = jwtTokenProvider.getUserUuidFromToken(token);
        String tenantUuid  = jwtTokenProvider.getTenantUuidFromToken(token);
        String schemaName  = jwtTokenProvider.getTenantSchemaFromToken(token);
        List<String> roles = jwtTokenProvider.getRolesFromToken(token);

        if (StringUtils.hasText(tenantUuid)) {
            TenantContextHolder.setTenantId(tenantUuid);
            if (StringUtils.hasText(schemaName)) {
                TenantContextHolder.setTenantSchema(schemaName);
            }
        }

        List<SimpleGrantedAuthority> authorities = roles == null
                ? List.of()
                : roles.stream()
                       .map(SimpleGrantedAuthority::new)
                       .collect(Collectors.toList());

        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(userUuid, null, authorities);
        auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private String extractToken(HttpServletRequest request) {
        String bearer = request.getHeader("Authorization");
        if (StringUtils.hasText(bearer) && bearer.startsWith("Bearer ")) {
            return bearer.substring(7);
        }
        return null;
    }
}
