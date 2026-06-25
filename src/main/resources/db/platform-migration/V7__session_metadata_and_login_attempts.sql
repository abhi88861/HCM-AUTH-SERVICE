-- ============================================================
-- V7__session_metadata_and_login_attempts.sql
--
-- 1. refresh_tokens: capture user-agent / IP / last-used-at so the
--    Sessions UI can render "Chrome on macOS · 1.2.3.4 · 5 min ago"
--    and we can mark the right row as "current" once the cookie
--    migration lands.
-- 2. login_attempts: per-attempt audit log used for rate-limiting
--    visibility and anomaly detection.
-- ============================================================

SET search_path TO hcm;

-- ── REFRESH_TOKENS ───────────────────────────────────────────
ALTER TABLE refresh_tokens
    ADD COLUMN IF NOT EXISTS user_agent    VARCHAR(500),
    ADD COLUMN IF NOT EXISTS ip_address    VARCHAR(45),   -- IPv6 max
    ADD COLUMN IF NOT EXISTS last_used_at  TIMESTAMP;

-- ── LOGIN_ATTEMPTS ───────────────────────────────────────────
CREATE TABLE login_attempts (
    id          BIGSERIAL    PRIMARY KEY,
    uuid        UUID         UNIQUE NOT NULL,
    user_id     BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    email       VARCHAR(255) NOT NULL,
    side        VARCHAR(20)  NOT NULL,                    -- PLATFORM / TENANT
    success     BOOLEAN      NOT NULL,
    failure_reason VARCHAR(100),                          -- BAD_PASSWORD / ACCOUNT_LOCKED / TENANT_SUSPENDED / NO_SUCH_USER / MFA_REQUIRED / OK
    ip_address  VARCHAR(45),
    user_agent  VARCHAR(500),
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100)
);

CREATE INDEX idx_login_attempts_email_created    ON login_attempts (email, created_at DESC);
CREATE INDEX idx_login_attempts_ip_created       ON login_attempts (ip_address, created_at DESC);
CREATE INDEX idx_login_attempts_user_created     ON login_attempts (user_id, created_at DESC);
