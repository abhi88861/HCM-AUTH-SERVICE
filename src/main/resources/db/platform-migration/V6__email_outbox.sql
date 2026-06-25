-- ============================================================
-- V6__email_outbox.sql
--
-- Reliable email delivery via outbox pattern: every send first writes
-- a row in QUEUED status, the EmailOutboxScheduler picks them up and
-- transitions them through SENT or RETRY → FAILED.
--
-- Failed-after-max-attempts rows are kept so the super admin can inspect
-- deliverability issues; they're not auto-purged.
-- ============================================================

SET search_path TO hcm;

CREATE TABLE email_outbox (
    id              BIGSERIAL    PRIMARY KEY,
    uuid            UUID         UNIQUE NOT NULL,

    -- Routing
    tenant_id       BIGINT       REFERENCES tenants(id) ON DELETE SET NULL,
    to_address      VARCHAR(320) NOT NULL,
    cc_addresses    TEXT,                       -- comma-separated
    bcc_addresses   TEXT,
    from_address    VARCHAR(320) NOT NULL,
    from_name       VARCHAR(200),
    reply_to        VARCHAR(320),

    -- Content (rendered HTML/text captured at enqueue so a later template
    -- change cannot retroactively alter what we sent)
    template_name   VARCHAR(100) NOT NULL,
    subject         VARCHAR(500) NOT NULL,
    body_html       TEXT         NOT NULL,
    body_text       TEXT,                       -- plaintext fallback
    variables_json  TEXT,                       -- audit: source variables

    -- Tenant branding (resolved at enqueue so logo URL doesn't expire
    -- before send). logo_s3_key is the storage key — scheduler resolves
    -- it back to bytes at send time for inline CID embedding.
    logo_s3_key     VARCHAR(500),

    -- Delivery state
    status          VARCHAR(20)  NOT NULL DEFAULT 'QUEUED',  -- QUEUED, SENT, RETRY, FAILED
    attempts        INTEGER      NOT NULL DEFAULT 0,
    max_attempts    INTEGER      NOT NULL DEFAULT 5,
    next_attempt_at TIMESTAMP,
    last_attempt_at TIMESTAMP,
    sent_at         TIMESTAMP,
    last_error      TEXT,

    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by      VARCHAR(100),
    updated_by      VARCHAR(100)
);

CREATE INDEX idx_email_outbox_status_next
    ON email_outbox (status, next_attempt_at)
    WHERE status IN ('QUEUED', 'RETRY');

CREATE INDEX idx_email_outbox_tenant       ON email_outbox (tenant_id);
CREATE INDEX idx_email_outbox_created_at   ON email_outbox (created_at DESC);
