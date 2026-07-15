package hcm.auth.event;

/**
 * Single source of truth for Kafka topic names. Per ADR-0003.
 * Copied out of the former {@code hcm-common} shared library so this service
 * is self-contained.
 *
 * <p>Naming: {@code {aggregate}.lifecycle.v{n}} for domain events,
 * {@code {aggregate}.outbound.v{n}} for outbound side-effect commands.
 * Major-version bump ({@code v2}) only on breaking payload changes.</p>
 *
 * <p>Partition key: {@code tenantId} (set in {@link KafkaEvent#tenantId()}).</p>
 */
public final class TopicCatalog {

    private TopicCatalog() {}

    public static final String TENANT_LIFECYCLE       = "tenant.lifecycle.v1";
    public static final String EMPLOYEE_LIFECYCLE     = "employee.lifecycle.v1";
    public static final String RECRUITMENT_LIFECYCLE  = "recruitment.lifecycle.v1";
    public static final String ATTENDANCE_LIFECYCLE   = "attendance.lifecycle.v1";
    public static final String LEAVE_LIFECYCLE        = "leave.lifecycle.v1";
    public static final String PAYROLL_LIFECYCLE      = "payroll.lifecycle.v1";
    public static final String PERFORMANCE_LIFECYCLE  = "performance.lifecycle.v1";
    public static final String BILLING_LIFECYCLE      = "billing.lifecycle.v1";

    public static final String NOTIFICATION_OUTBOUND  = "notification.outbound.v1";

    public static final String IMPORT_LIFECYCLE       = "import.lifecycle.v1";
    public static final String DOCUMENT_LIFECYCLE     = "document.lifecycle.v1";
    public static final String TICKET_LIFECYCLE       = "ticket.lifecycle.v1";

    public static final String AUDIT_EVENTS           = "audit.events.v1";
    public static final String DEAD_LETTER            = "dead-letter.v1";

    // ── Auth Service outbound (spec §A.20) ──
    public static final String AUTH_EVENTS            = "auth.events.v1";

    // ── Billing Service events (consumed by Auth — spec §A.20) ──
    public static final String BILLING_EVENTS         = "billing.events.v1";

    // ── Employee Service events (consumed by Auth — spec §A.20) ──
    public static final String EMPLOYEE_EVENTS        = "employee.events.v1";

    // Reserved for future use
    public static final String WORKFLOW_LIFECYCLE     = "workflow.lifecycle.v1";
    public static final String AI_REQUESTS            = "ai.requests.v1";

    // ── header keys (also inside the envelope; here for consumer filtering) ──
    public static final String HEADER_TRACE_ID    = "x-trace-id";
    public static final String HEADER_TENANT_ID   = "x-tenant-id";
    public static final String HEADER_EVENT_TYPE  = "x-event-type";
    public static final String HEADER_EVENT_ID    = "x-event-id";
}
