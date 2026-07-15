package hcm.auth.tenancy;

import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Shared per-tenant Flyway provisioner. Per ADR-0002. Copied out of the former
 * {@code hcm-common} shared library so this service is self-contained.
 * <ul>
 *   <li>{@code spring.flyway.enabled=false} at boot — Flyway never runs against a global schema.</li>
 *   <li>Migrations live under {@code classpath:db/auth/tenant-migration}.</li>
 *   <li>History table is {@code flyway_schema_history_{servicename}} (passed in by subclass).</li>
 *   <li>Provisioner is called when a {@code TENANT_CREATED} event arrives or lazily on first request.</li>
 * </ul>
 *
 * <p>{@link AuthTenantProvisioner} extends this with the auth-service history table name.</p>
 */
@Slf4j
public abstract class AbstractTenantProvisioner {

    private static final Pattern SAFE_SCHEMA = Pattern.compile("^[a-z][a-z0-9_]{1,62}$");
    private final Set<String> migrated = ConcurrentHashMap.newKeySet();

    private final DataSource dataSource;
    private final String historyTable;
    private final String migrationLocation;

    protected AbstractTenantProvisioner(DataSource dataSource, String historyTable) {
        this(dataSource, historyTable, "classpath:db/auth/tenant-migration");
    }

    protected AbstractTenantProvisioner(DataSource dataSource, String historyTable, String migrationLocation) {
        this.dataSource = dataSource;
        this.historyTable = historyTable;
        this.migrationLocation = migrationLocation;
    }

    /**
     * Idempotent. Creates the schema if missing, then runs Flyway against it.
     * Caches successful provisions in-memory so subsequent calls are no-ops.
     */
    public void ensureProvisioned(String schemaName) {
        if (schemaName == null) return;
        if (!SAFE_SCHEMA.matcher(schemaName).matches()) {
            throw new IllegalArgumentException("Invalid tenant schema: " + schemaName);
        }
        if (migrated.contains(schemaName)) return;

        synchronized (schemaName.intern()) {
            if (migrated.contains(schemaName)) return;

            log.info("Provisioning schema '{}' with history table '{}'", schemaName, historyTable);
            createSchemaIfMissing(schemaName);
            clearBadBaseline(schemaName);

            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(schemaName)
                    .defaultSchema(schemaName)
                    .locations(migrationLocation)
                    .baselineOnMigrate(true)
                    .baselineVersion("0")
                    .table(historyTable)
                    .load();
            flyway.migrate();

            migrated.add(schemaName);
            log.info("Provisioning complete for schema '{}'", schemaName);
        }
    }

    /** List every {@code company_*} schema currently in the database. */
    public List<String> listTenantSchemas() {
        List<String> schemas = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT schema_name FROM information_schema.schemata " +
                     "WHERE schema_name LIKE 'company_%' ORDER BY schema_name")) {
            while (rs.next()) {
                schemas.add(rs.getString(1));
            }
        } catch (Exception e) {
            log.error("Failed to list tenant schemas: {}", e.getMessage(), e);
        }
        return schemas;
    }

    /**
     * Re-run migrations against every tenant schema. Called by ops when a new V{n}
     * file is released. Safe — Flyway skips applied versions.
     */
    public void migrateAllTenants() {
        for (String schema : listTenantSchemas()) {
            migrated.remove(schema); // force re-provision so new V{n} runs
            ensureProvisioned(schema);
        }
    }

    private void createSchemaIfMissing(String schema) {
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement()) {
            st.execute("CREATE SCHEMA IF NOT EXISTS \"" + schema + "\"");
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to create schema '" + schema + "': " + e.getMessage(), e);
        }
    }

    /**
     * Drops the Flyway history table if it contains only a wrong baseline entry
     * (version != "0"). Fixes the state left by a prior run that used the default
     * baselineVersion="1", which silently skipped V1 migrations.
     */
    private void clearBadBaseline(String schema) {
        String full = "\"" + schema + "\".\"" + historyTable + "\"";
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement()) {
            ResultSet rs = st.executeQuery(
                    "SELECT COUNT(*) FROM " + full +
                    " WHERE NOT (type = 'BASELINE' AND version <> '0')");
            rs.next();
            if (rs.getInt(1) == 0) {
                st.execute("DROP TABLE IF EXISTS " + full);
                log.warn("Dropped stale Flyway history table {} — wrong baseline entry only", full);
            }
        } catch (Exception e) {
            log.debug("clearBadBaseline: {} not present or not queryable ({})", full, e.getMessage());
        }
    }
}
