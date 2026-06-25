-- ============================================================
-- V8__audit_logs_and_subscription_history.sql
--
-- 1. audit_logs: general-purpose action audit (login, logout, password
--    change, role grant, MFA changes, permission changes, etc.).
--    login_attempts (V7) is kept separate for per-attempt anomaly
--    detection — that's narrower scope.
-- 2. subscription_history: plan/price changes + billing events per tenant.
-- ============================================================

SET search_path TO hcm;

-- ── AUDIT_LOGS ───────────────────────────────────────────────
CREATE TABLE audit_logs (
    id            BIGSERIAL    PRIMARY KEY,
    uuid          UUID         UNIQUE NOT NULL,
    tenant_id     BIGINT       REFERENCES tenants(id) ON DELETE SET NULL,
    user_id       BIGINT       REFERENCES users(id)   ON DELETE SET NULL,
    actor_email   VARCHAR(255),                              -- snapshot at write time
    action        VARCHAR(60)  NOT NULL,                     -- e.g. LOGIN, PASSWORD_RESET, ROLE_ASSIGNED
    resource_type VARCHAR(60),                               -- TENANT / USER / ROLE / PERMISSION / SESSION / etc.
    resource_id   VARCHAR(100),                              -- string so we can store UUID or numeric
    ip_address    VARCHAR(45),
    user_agent    VARCHAR(500),
    metadata_json TEXT,
    created_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by    VARCHAR(100),
    updated_by    VARCHAR(100)
);

CREATE INDEX idx_audit_tenant_created ON audit_logs (tenant_id, created_at DESC);
CREATE INDEX idx_audit_user_created   ON audit_logs (user_id,   created_at DESC);
CREATE INDEX idx_audit_action_created ON audit_logs (action,    created_at DESC);

-- ── SUBSCRIPTION_HISTORY ─────────────────────────────────────
-- One row per plan/billing-state change. Kept append-only.
CREATE TABLE subscription_history (
    id              BIGSERIAL    PRIMARY KEY,
    uuid            UUID         UNIQUE NOT NULL,
    tenant_id       BIGINT       NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    event_type      VARCHAR(40)  NOT NULL,    -- TRIAL_STARTED / PLAN_CHANGED / TRIAL_ENDED / SUSPENDED / REACTIVATED / CANCELLED
    from_plan       VARCHAR(30),
    to_plan         VARCHAR(30),
    from_status     VARCHAR(20),
    to_status       VARCHAR(20),
    amount          NUMERIC(12,2),
    currency        VARCHAR(10),
    razorpay_payment_id    VARCHAR(100),
    razorpay_subscription_id VARCHAR(100),
    effective_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    notes           VARCHAR(500),
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by      VARCHAR(100),
    updated_by      VARCHAR(100)
);

CREATE INDEX idx_subhist_tenant_effective ON subscription_history (tenant_id, effective_at DESC);
CREATE INDEX idx_subhist_event_type       ON subscription_history (event_type);
