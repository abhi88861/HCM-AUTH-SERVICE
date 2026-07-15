package hcm.auth.tenancy;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/**
 * Runs platform-global Flyway migrations against the {@code hcm} schema once at boot.
 *
 * <p>Per ADR-0002, boot-time Spring Flyway auto-migration is disabled. Two provisioners
 * replace it:</p>
 * <ul>
 *   <li>This class — runs {@code classpath:db/auth/platform-migration} against {@code hcm}.</li>
 *   <li>{@link AuthTenantProvisioner} — runs {@code classpath:db/auth/tenant-migration}
 *       against each {@code company_{code}} schema on demand.</li>
 * </ul>
 *
 * <p>Owns:</p>
 * <ul>
 *   <li>{@code tenants} — tenant master (until billing-service takes ownership)</li>
 *   <li>{@code email_outbox} — outbound mail queue</li>
 *   <li>{@code subscription_history} — plan-change audit</li>
 *   <li>{@code audit_events} — platform-wide audit log</li>
 *   <li>(legacy) {@code users}, {@code roles}, {@code permissions} — will be split
 *       to per-tenant schemas in a follow-up migration; today still platform-side
 *       for super-admin access.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PlatformFlywayInitializer {

    private final DataSource dataSource;

    @Value("${auth.platform-migration.location:classpath:db/auth/platform-migration}")
    private String migrationLocation;

    @Value("${auth.platform-migration.history-table:flyway_schema_history}")
    private String historyTable;

    @Value("${auth.platform-schema:hcm}")
    private String platformSchema;

    @Value("${auth.platform-migration.repair-on-migrate:true}")
    private boolean repairOnMigrate;

    @PostConstruct
    public void run() {
        log.info("PlatformFlywayInitializer: migrating schema '{}' from {} (history: {})",
                platformSchema, migrationLocation, historyTable);

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas(platformSchema)
                .defaultSchema(platformSchema)
                .locations(migrationLocation)
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .table(historyTable)
                .load();

        if (repairOnMigrate) {
            log.info("PlatformFlywayInitializer: running flyway.repair() to reconcile checksums");
            flyway.repair();
        }

        flyway.migrate();
        log.info("PlatformFlywayInitializer: schema '{}' is at version {}",
                platformSchema, flyway.info().current() != null
                        ? flyway.info().current().getVersion() : "none");
    }
}
