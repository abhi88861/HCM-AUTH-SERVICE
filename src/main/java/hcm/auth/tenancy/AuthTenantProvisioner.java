package hcm.auth.tenancy;

import hcm.common.tenancy.AbstractTenantProvisioner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/**
 * Per-tenant Flyway provisioner for auth-service.
 *
 * <p>Runs {@code classpath:db/tenant-migration} against each
 * {@code company_{code}} schema, tracked via
 * {@code flyway_schema_history_auth}. Subclassed from
 * {@link AbstractTenantProvisioner} which handles schema creation,
 * idempotency, and stale-baseline cleanup.</p>
 *
 * <p>Invoked from:</p>
 * <ul>
 *   <li>{@code TenantCreatedEventListener} on first creation (the {@code TENANT_CREATED} flow).</li>
 *   <li>{@code JwtAuthFilter} (via hcm-common) lazily on first request for a tenant
 *       whose schema hasn't been provisioned yet — handles restart-after-creation.</li>
 * </ul>
 */
@Component
public class AuthTenantProvisioner extends AbstractTenantProvisioner {

    public AuthTenantProvisioner(
            DataSource dataSource,
            @Value("${auth.tenant-migration.history-table:flyway_schema_history_auth}") String historyTable,
            @Value("${auth.tenant-migration.location:classpath:db/tenant-migration}") String migrationLocation) {
        super(dataSource, historyTable, migrationLocation);
    }
}
