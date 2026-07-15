package hcm.auth.event;

/**
 * Canonical event type identifiers used in {@link KafkaEvent#eventType()}.
 * Per ADR-0003. Copied out of the former {@code hcm-common} shared library so
 * this service is self-contained. Strings — not an enum — so a new event type
 * added by one producer does not require every consumer to redeploy.
 */
public final class EventType {

    private EventType() {}

    // ── tenant.lifecycle.v1 ────────────────────────────────────────────────
    public static final String TENANT_CREATED      = "TENANT_CREATED";
    public static final String TENANT_SUSPENDED    = "TENANT_SUSPENDED";
    public static final String TENANT_REACTIVATED  = "TENANT_REACTIVATED";
    public static final String TENANT_PLAN_CHANGED = "TENANT_PLAN_CHANGED";

    // ── employee.lifecycle.v1 ──────────────────────────────────────────────
    public static final String EMPLOYEE_CREATED    = "EMPLOYEE_CREATED";
    public static final String EMPLOYEE_UPDATED    = "EMPLOYEE_UPDATED";
    public static final String EMPLOYEE_TERMINATED = "EMPLOYEE_TERMINATED";
    public static final String EMPLOYEE_REHIRED    = "EMPLOYEE_REHIRED";

    // ── recruitment.lifecycle.v1 ───────────────────────────────────────────
    public static final String CANDIDATE_HIRED     = "CANDIDATE_HIRED";
    public static final String CANDIDATE_REJECTED  = "CANDIDATE_REJECTED";
    public static final String OFFER_ACCEPTED      = "OFFER_ACCEPTED";

    // ── attendance.lifecycle.v1 ────────────────────────────────────────────
    public static final String ATTENDANCE_CORRECTION_APPROVED = "ATTENDANCE_CORRECTION_APPROVED";
    public static final String ATTENDANCE_LOCKED              = "ATTENDANCE_LOCKED";

    // ── leave.lifecycle.v1 ─────────────────────────────────────────────────
    public static final String LEAVE_REQUESTED = "LEAVE_REQUESTED";
    public static final String LEAVE_APPROVED  = "LEAVE_APPROVED";
    public static final String LEAVE_REJECTED  = "LEAVE_REJECTED";
    public static final String LEAVE_CANCELLED = "LEAVE_CANCELLED";

    // ── payroll.lifecycle.v1 ───────────────────────────────────────────────
    public static final String PAYROLL_INITIATED = "PAYROLL_INITIATED";
    public static final String PAYROLL_APPROVED  = "PAYROLL_APPROVED";
    public static final String PAYROLL_LOCKED    = "PAYROLL_LOCKED";
    public static final String PAYROLL_COMPLETED = "PAYROLL_COMPLETED";

    // ── performance.lifecycle.v1 ───────────────────────────────────────────
    public static final String REVIEW_CYCLE_STARTED = "REVIEW_CYCLE_STARTED";
    public static final String REVIEW_SUBMITTED     = "REVIEW_SUBMITTED";
    public static final String REVIEW_FINALIZED     = "REVIEW_FINALIZED";

    // ── billing.lifecycle.v1 ───────────────────────────────────────────────
    public static final String SUBSCRIPTION_EXPIRING = "SUBSCRIPTION_EXPIRING";
    public static final String SUBSCRIPTION_EXPIRED  = "SUBSCRIPTION_EXPIRED";
    public static final String SUBSCRIPTION_RENEWED  = "SUBSCRIPTION_RENEWED";
    public static final String PAYMENT_SUCCESSFUL    = "PAYMENT_SUCCESSFUL";
    public static final String PAYMENT_FAILED        = "PAYMENT_FAILED";
    public static final String SEAT_INCREASED        = "SEAT_INCREASED";

    // ── notification.outbound.v1 ───────────────────────────────────────────
    public static final String SEND_EMAIL  = "SEND_EMAIL";
    public static final String SEND_INAPP  = "SEND_INAPP";

    // ── import.lifecycle.v1 ────────────────────────────────────────────────
    public static final String IMPORT_JOB_STARTED   = "IMPORT_JOB_STARTED";
    public static final String IMPORT_JOB_COMPLETED = "IMPORT_JOB_COMPLETED";
    public static final String IMPORT_JOB_FAILED    = "IMPORT_JOB_FAILED";

    // ── document.lifecycle.v1 ──────────────────────────────────────────────
    public static final String DOCUMENT_UPLOADED = "DOCUMENT_UPLOADED";
    public static final String DOCUMENT_APPROVED = "DOCUMENT_APPROVED";
    public static final String DOCUMENT_REJECTED = "DOCUMENT_REJECTED";

    // ── ticket.lifecycle.v1 ────────────────────────────────────────────────
    public static final String TICKET_CREATED        = "TICKET_CREATED";
    public static final String TICKET_STATUS_CHANGED = "TICKET_STATUS_CHANGED";
}
