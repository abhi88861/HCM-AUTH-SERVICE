package hcm.auth.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** Enables @Async (used by AuditEventListener). */
@Configuration
@EnableAsync
public class AsyncConfig { }
