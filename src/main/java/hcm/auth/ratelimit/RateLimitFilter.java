package hcm.auth.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import hcm.auth.audit.LoginAttemptService;
import hcm.auth.dto.response.ApiResponse;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Component
@Order(2)
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter   rateLimiter;
    private final ObjectMapper  objectMapper;

    private static final Map<String, RateLimitPolicy> ROUTE_POLICY = Map.of(
            "POST:/api/auth/tenant/login",            RateLimitPolicy.LOGIN,
            "POST:/api/auth/platform/login",          RateLimitPolicy.LOGIN,
            "POST:/api/auth/tenant/mfa/verify",       RateLimitPolicy.LOGIN,
            "POST:/api/auth/platform/mfa/verify",     RateLimitPolicy.LOGIN,
            "POST:/api/auth/tenant/register",         RateLimitPolicy.SIGNUP,
            "POST:/api/auth/tenant/forgot-password",  RateLimitPolicy.FORGOT_PASSWORD
    );

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        RateLimitPolicy policy = policyFor(request);
        if (policy == null) {
            chain.doFilter(request, response);
            return;
        }

        String key = keyFor(policy, request);
        ConsumptionProbe probe = rateLimiter.tryConsume(policy, key);

        if (probe.isConsumed()) {
            response.addHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
            chain.doFilter(request, response);
            return;
        }

        long retryAfterSeconds = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()));
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.addHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        objectMapper.writeValue(
                response.getWriter(),
                ApiResponse.error(
                        "Too many requests. Try again in " + retryAfterSeconds + "s."));
    }

    private RateLimitPolicy policyFor(HttpServletRequest request) {
        return ROUTE_POLICY.get(request.getMethod() + ":" + request.getRequestURI());
    }

    private String keyFor(RateLimitPolicy policy, HttpServletRequest request) {
        String ip = LoginAttemptService.extractIp(request);
        return switch (policy) {
            case LOGIN           -> ip + "|" + headerEmailOrEmpty(request);
            case SIGNUP          -> ip;
            case FORGOT_PASSWORD -> headerEmailOrEmpty(request);
            case API_GENERAL     -> ip;
        };
    }

    private String headerEmailOrEmpty(HttpServletRequest request) {
        String v = request.getHeader("X-Auth-Email");
        return v != null ? v.trim().toLowerCase() : "";
    }
}