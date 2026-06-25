package hcm.auth.config;

import org.springframework.context.annotation.Configuration;

/**
 * Redis configuration — DISABLED until Docker infrastructure is set up.
 * Re-enable by adding spring-boot-starter-data-redis + bucket4j-lettuce
 * to pom.xml and setting redis.enabled=true in application.properties.
 */
@Configuration
public class RedisConfig {
    // No-op: Redis dependencies removed for local dev without Docker.
}
