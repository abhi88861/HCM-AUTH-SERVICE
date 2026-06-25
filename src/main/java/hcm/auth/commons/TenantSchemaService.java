package hcm.auth.commons;

import hcm.auth.tenancy.AuthTenantProvisioner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.regex.Pattern;

/**
 * Thin wrapper around {@link AuthTenantProvisioner} for legacy callers that
 * still depend on this service. New code should inject
 * {@code AuthTenantProvisioner} (or the {@code AbstractTenantProvisioner}
 * interface) directly.
 *
 * <p>Kept because {@code TenantAuthServiceImpl} also needs
 * {@link #safeDropSchema(String)} as a rollback action — that responsibility
 * lives here, not in the shared provisioner.</p>
 *
 * @deprecated direct use is discouraged. Inject {@link AuthTenantProvisioner}
 *             for provisioning; use {@link #safeDropSchema(String)} only as a
 *             compensating action.
 */
@Deprecated
@Service
@RequiredArgsConstructor
@Slf4j
public class TenantSchemaService {

    private static final Pattern SAFE_SCHEMA_NAME = Pattern.compile("^[a-z][a-z0-9_]{1,62}$");

    private final DataSource dataSource;
    private final AuthTenantProvisioner provisioner;

    /**
     * Create a tenant schema and run all per-tenant Flyway migrations against it.
     * Rolls back (drops the schema) if migration fails.
     */
    public void createTenantSchema(String schemaName) {
        validateSchemaName(schemaName);
        log.info("Creating tenant schema: {}", schemaName);
        try {
            provisioner.ensureProvisioned(schemaName);
            log.info("Tenant schema ready: {}", schemaName);
        } catch (Exception ex) {
            log.error("Provisioning failed for schema {} — rolling back schema creation", schemaName, ex);
            safeDropSchema(schemaName);
            throw new RuntimeException("Tenant schema migration failed: " + schemaName, ex);
        }
    }

    /**
     * Drops a tenant schema. Irreversible.
     * Used by registration rollback and tenant deletion.
     */
    public void dropTenantSchema(String schemaName) {
        validateSchemaName(schemaName);
        log.warn("DROPPING tenant schema: {} — irreversible!", schemaName);
        try (var conn = dataSource.getConnection();
             var stmt = conn.createStatement()) {
            stmt.execute("DROP SCHEMA IF EXISTS \"" + schemaName + "\" CASCADE");
            log.info("Tenant schema dropped: {}", schemaName);
        } catch (Exception e) {
            throw new RuntimeException("Failed to drop schema: " + schemaName, e);
        }
    }

    /** Best-effort drop used during compensating actions — never throws. */
    public void safeDropSchema(String schemaName) {
        try {
            dropTenantSchema(schemaName);
        } catch (Exception ex) {
            log.error("Compensating drop of schema {} failed: {}", schemaName, ex.getMessage());
        }
    }

    private void validateSchemaName(String schemaName) {
        if (schemaName == null || !SAFE_SCHEMA_NAME.matcher(schemaName).matches()) {
            throw new IllegalArgumentException(
                    "Invalid schema name: " + schemaName +
                            " — must match " + SAFE_SCHEMA_NAME.pattern());
        }
    }
}
