-- ═══════════════════════════════════════════════════════════════════════════
-- V7 — Defensive schema patch for existing dev databases.
--
-- When the previous V1-V6 chain was consolidated into a single V1, existing
-- dev DBs already had flyway_schema_history at v6, so Flyway skips the new V1
-- entirely ("schema is up to date"). This migration idempotently adds any
-- columns / tables the consolidated V1 defines but earlier V1-V6 did not.
--
-- FRESH INSTALLS: consolidated V1 creates every column; V7 becomes a no-op.
-- EXISTING DEV DBS: V7 fills the gaps so Hibernate schema-validate passes.
--
-- All statements are idempotent (IF NOT EXISTS / IF EXISTS guards).
-- ═══════════════════════════════════════════════════════════════════════════

SET search_path TO hcm;

-- ── permissions.is_active (present in tenant V1 + consolidated platform V1) ──
ALTER TABLE IF EXISTS permissions
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;

-- ── users columns added since old V1 ────────────────────────────────────────
ALTER TABLE IF EXISTS users
    ADD COLUMN IF NOT EXISTS employee_fk         UUID,
    ADD COLUMN IF NOT EXISTS password_expires_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS token_version       BIGINT  NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS is_first_login      BOOLEAN NOT NULL DEFAULT FALSE;
