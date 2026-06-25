-- ============================================================
-- V4__add_password_mfa_lockout_token_hash.sql
--
-- Workday-style authentication upgrades:
--   1. users        : password_hash, mfa_enabled, failed_login_attempts,
--                     locked_until, password_changed_at, email_verified_at
--   2. tenants      : schema_name, max_employees, industry, country, timezone
--                     (columns referenced by Tenant entity but missing from V2)
--   3. otp_tokens   : code_hash (replaces plaintext otp_code lookup),
--                     attempts counter (brute-force lock at 5)
--   4. refresh_tokens : token_hash (replaces plaintext token lookup)
--   5. Per-tenant email uniqueness (drop global uniq, add composite uniq)
-- ============================================================

SET search_path TO hcm;

-- ── USERS ────────────────────────────────────────────────────
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS password_hash          VARCHAR(100),
    ADD COLUMN IF NOT EXISTS mfa_enabled            BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS failed_login_attempts  INTEGER      NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS locked_until           TIMESTAMP,
    ADD COLUMN IF NOT EXISTS password_changed_at    TIMESTAMP,
    ADD COLUMN IF NOT EXISTS email_verified_at      TIMESTAMP;

-- NOTE: per-tenant email uniqueness (Workday allows same email at different companies)
-- is deferred to Phase 2 — it requires a tenant selector at login and JPA repo changes.
-- For now, email stays globally unique (constraint from V2 is retained).

-- ── TENANTS ──────────────────────────────────────────────────
ALTER TABLE tenants
    ADD COLUMN IF NOT EXISTS schema_name    VARCHAR(100),
    ADD COLUMN IF NOT EXISTS max_employees  INTEGER      NOT NULL DEFAULT 10,
    ADD COLUMN IF NOT EXISTS industry       VARCHAR(100),
    ADD COLUMN IF NOT EXISTS country        VARCHAR(50)  NOT NULL DEFAULT 'IN',
    ADD COLUMN IF NOT EXISTS timezone       VARCHAR(50)  NOT NULL DEFAULT 'Asia/Kolkata';

-- schema_name must be unique once populated
CREATE UNIQUE INDEX IF NOT EXISTS uq_tenants_schema_name
    ON tenants (schema_name) WHERE schema_name IS NOT NULL;

-- ── OTP_TOKENS ───────────────────────────────────────────────
ALTER TABLE otp_tokens
    ADD COLUMN IF NOT EXISTS code_hash VARCHAR(64),
    ADD COLUMN IF NOT EXISTS attempts  INTEGER NOT NULL DEFAULT 0;

-- otp_code stays for back-compat read but new writes go to code_hash;
-- after one release we drop otp_code. For now allow null.
ALTER TABLE otp_tokens ALTER COLUMN otp_code DROP NOT NULL;

-- partial index for hot lookup path
CREATE INDEX IF NOT EXISTS idx_otp_user_purpose_used
    ON otp_tokens (user_id, purpose) WHERE used = FALSE;

-- ── ROLES ────────────────────────────────────────────────────
-- Role entity references tenant_id (custom roles per tenant)
ALTER TABLE roles
    ADD COLUMN IF NOT EXISTS tenant_id BIGINT REFERENCES tenants(id) ON DELETE CASCADE;
ALTER TABLE roles ALTER COLUMN name TYPE VARCHAR(100);

CREATE INDEX IF NOT EXISTS idx_roles_tenant_id  ON roles(tenant_id);
CREATE INDEX IF NOT EXISTS idx_roles_is_system  ON roles(is_system);

-- ── PERMISSIONS ──────────────────────────────────────────────
-- Permission entity references action, display_name, required_plan
ALTER TABLE permissions
    ADD COLUMN IF NOT EXISTS action        VARCHAR(20)  NOT NULL DEFAULT 'VIEW',
    ADD COLUMN IF NOT EXISTS display_name  VARCHAR(100),
    ADD COLUMN IF NOT EXISTS required_plan VARCHAR(30)  NOT NULL DEFAULT 'TRIAL';

-- ── REFRESH_TOKENS ───────────────────────────────────────────
ALTER TABLE refresh_tokens
    ADD COLUMN IF NOT EXISTS token_hash VARCHAR(64);

-- Old plaintext column will be removed in a later migration after rollout;
-- for now make it nullable so new rows can write to token_hash only.
ALTER TABLE refresh_tokens ALTER COLUMN token DROP NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_refresh_token_hash
    ON refresh_tokens (token_hash) WHERE token_hash IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_refresh_user_revoked
    ON refresh_tokens (user_id, revoked);
