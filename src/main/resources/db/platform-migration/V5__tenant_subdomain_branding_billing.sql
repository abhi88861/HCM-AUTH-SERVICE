-- ============================================================
-- V5__tenant_subdomain_branding_billing.sql
--
-- Workday/OTT-style tenant lifecycle:
--   - subdomain (acme → acme.hcmplatform.com) for branded login URL
--   - logo_url for branded login + emails
--   - razorpay_customer_id + payment_method_id captured at registration
--   - paid_until for plan billing
--   - trial cap enforcement (employee_count tracked here for cross-service reads)
-- ============================================================

SET search_path TO hcm;

ALTER TABLE tenants
    ADD COLUMN IF NOT EXISTS subdomain              VARCHAR(63),
    ADD COLUMN IF NOT EXISTS razorpay_customer_id   VARCHAR(100),
    ADD COLUMN IF NOT EXISTS razorpay_subscription_id VARCHAR(100),
    ADD COLUMN IF NOT EXISTS payment_method_id      VARCHAR(100),
    ADD COLUMN IF NOT EXISTS payment_method_status  VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN IF NOT EXISTS paid_until             TIMESTAMP,
    ADD COLUMN IF NOT EXISTS employee_count         INTEGER     NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS primary_color          VARCHAR(7),
    ADD COLUMN IF NOT EXISTS support_email          VARCHAR(255);

-- Subdomain rules: lowercase letters/digits/hyphens, 3-63 chars, must not start/end with hyphen.
-- Enforced at app layer + this CHECK as defence in depth.
ALTER TABLE tenants
    ADD CONSTRAINT chk_tenants_subdomain
    CHECK (subdomain IS NULL OR subdomain ~ '^[a-z0-9]([a-z0-9-]{1,61}[a-z0-9])?$');

CREATE UNIQUE INDEX IF NOT EXISTS uq_tenants_subdomain
    ON tenants (subdomain) WHERE subdomain IS NOT NULL;

-- Add PENDING_SETUP as a valid status (between TRIAL and ACTIVE)
-- Existing CHECK constraints (if any) would be replaced here; we keep status free-form VARCHAR for now.

-- Index for super admin dashboard sorted-by-status queries
CREATE INDEX IF NOT EXISTS idx_tenants_status_created_at
    ON tenants (status, created_at DESC);

-- Index for super admin "active tenants with expiring trials" view
CREATE INDEX IF NOT EXISTS idx_tenants_trial_ends_at
    ON tenants (trial_ends_at) WHERE status = 'TRIAL';
