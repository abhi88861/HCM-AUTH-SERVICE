-- ============================================================
-- V9__mfa_totp.sql
--
-- Adds TOTP secret + recovery codes to users. We keep mfa_method so the
-- existing email-OTP flow keeps working for users who haven't opted in.
--
--   mfa_method      EMAIL  (default — uses OTP via OtpService)
--                   TOTP   (Google Authenticator / Authy / 1Password)
--   mfa_secret      base32 TOTP shared secret (encrypted at rest is a
--                   Phase-2 follow-up — out of scope here)
--   backup_codes_json  JSON array of one-time recovery codes
-- ============================================================

SET search_path TO hcm;

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS mfa_method        VARCHAR(20)  NOT NULL DEFAULT 'EMAIL',
    ADD COLUMN IF NOT EXISTS mfa_secret        VARCHAR(100),
    ADD COLUMN IF NOT EXISTS mfa_setup_pending BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS backup_codes_json TEXT;
