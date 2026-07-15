-- ============================================================
-- HCM-AUTH-SERVICE — Consolidated platform schema (hcm)
--
-- Single init migration for local development. Every table uses
-- UUID v7 PKs generated in the application (BaseEntity.prePersist).
--
-- Owns:
--   tenants, users, roles, permissions, role_permissions, user_roles,
--   otp_tokens, refresh_tokens, login_attempts, audit_logs, email_outbox,
--   action_codes, module_registry,
--   platform_roles, platform_role_permissions,
--   platform_users, platform_user_roles,
--   impersonation_audit, mfa_credentials, sso_configurations.
--
-- Per SRS §6 there is NO seed data — the Platform Super Admin
-- provisions the master catalog via bootstrap + admin CRUD APIs.
-- ============================================================

CREATE SCHEMA IF NOT EXISTS hcm;
SET search_path TO hcm;

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ── TENANTS (superset for auth + billing) ────────────────────
CREATE TABLE tenants (
    id                        UUID          PRIMARY KEY,
    tenant_id                 VARCHAR(100),
    branch_id                 UUID,
    version                   BIGINT        NOT NULL DEFAULT 0,
    status                    VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted                BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by                VARCHAR(100),
    deleted_at                TIMESTAMP,
    created_by                VARCHAR(100),
    updated_by                VARCHAR(100),
    created_at                TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at                TIMESTAMP     NOT NULL DEFAULT NOW(),

    -- Auth-side columns
    name                      VARCHAR(200)  NOT NULL DEFAULT '',
    slug                      VARCHAR(100)  UNIQUE,
    subdomain                 VARCHAR(100)  UNIQUE,
    schema_name               VARCHAR(100)  UNIQUE,
    email                     VARCHAR(255),
    phone                     VARCHAR(20),
    logo_url                  VARCHAR(500),
    primary_color             VARCHAR(7),
    support_email             VARCHAR(255),
    tenant_status             VARCHAR(30)   NOT NULL DEFAULT 'TRIAL',
    plan                      VARCHAR(30)   NOT NULL DEFAULT 'TRIAL',
    trial_ends_at             TIMESTAMP,
    paid_until                TIMESTAMP,
    employee_count            INTEGER       NOT NULL DEFAULT 0,
    max_employees             INTEGER       NOT NULL DEFAULT 15,
    razorpay_customer_id      VARCHAR(100),
    razorpay_subscription_id  VARCHAR(100),
    payment_method_id         VARCHAR(100),
    payment_method_status     VARCHAR(30)   NOT NULL DEFAULT 'PENDING',
    industry                  VARCHAR(200),
    country                   VARCHAR(50)   NOT NULL DEFAULT 'IN',
    timezone                  VARCHAR(100)  NOT NULL DEFAULT 'Asia/Kolkata',

    -- Billing-side columns
    company_code              VARCHAR(50)   UNIQUE,
    company_name              VARCHAR(300),
    company_display_name      VARCHAR(300),
    company_size              VARCHAR(20),
    company_type              VARCHAR(50),
    tenant_email              VARCHAR(255),
    country_code              VARCHAR(10),
    currency_code             VARCHAR(10),
    locale                    VARCHAR(20),
    admin_email               VARCHAR(255),
    admin_first_name          VARCHAR(100),
    admin_last_name           VARCHAR(100),
    admin_phone               VARCHAR(20),
    suspended_reason          TEXT,
    suspended_at              TIMESTAMP,
    activated_at              TIMESTAMP,
    deactivated_at            TIMESTAMP,

    CONSTRAINT chk_tenants_subdomain
        CHECK (subdomain IS NULL OR subdomain ~ '^[a-z0-9]([a-z0-9-]{1,61}[a-z0-9])?$')
);

CREATE INDEX ix_tenants_status              ON tenants(tenant_status);
CREATE INDEX ix_tenants_status_created_at   ON tenants(tenant_status, created_at DESC);
CREATE INDEX ix_tenants_trial_ends_at       ON tenants(trial_ends_at) WHERE tenant_status = 'TRIAL';
CREATE INDEX ix_tenants_company_code        ON tenants(company_code);

-- ── PERMISSIONS (spec §7 catalog) ────────────────────────────
CREATE TABLE permissions (
    id             UUID          PRIMARY KEY,
    tenant_id      VARCHAR(100),
    branch_id      UUID,
    version        BIGINT        NOT NULL DEFAULT 0,
    status         VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted     BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by     VARCHAR(100),
    deleted_at     TIMESTAMP,
    created_by     VARCHAR(100),
    updated_by     VARCHAR(100),
    created_at     TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMP     NOT NULL DEFAULT NOW(),

    module_code    VARCHAR(100)  NOT NULL,
    action_code    VARCHAR(100)  NOT NULL DEFAULT 'VIEW',
    name           VARCHAR(200)  NOT NULL,
    display_name   VARCHAR(200),
    description    VARCHAR(500),
    required_plan  VARCHAR(30)   NOT NULL DEFAULT 'TRIAL',
    is_system      BOOLEAN       NOT NULL DEFAULT TRUE,
    is_active      BOOLEAN       NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_permissions_module_action UNIQUE (module_code, action_code)
);

-- ── ROLES (spec §7) ──────────────────────────────────────────
CREATE TABLE roles (
    id            UUID          PRIMARY KEY,
    tenant_id     VARCHAR(100),
    branch_id     UUID,
    version       BIGINT        NOT NULL DEFAULT 0,
    status        VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by    VARCHAR(100),
    deleted_at    TIMESTAMP,
    created_by    VARCHAR(100),
    updated_by    VARCHAR(100),
    created_at    TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP     NOT NULL DEFAULT NOW(),

    name          VARCHAR(200)  NOT NULL,
    code          VARCHAR(100)  NOT NULL,
    description   VARCHAR(500),
    is_system     BOOLEAN       NOT NULL DEFAULT FALSE,
    tenant_fk     UUID          REFERENCES tenants(id) ON DELETE CASCADE,
    CONSTRAINT uq_roles_tenant_fk_code UNIQUE (tenant_fk, code)
);

CREATE INDEX idx_roles_tenant_fk ON roles(tenant_fk);
CREATE INDEX idx_roles_is_system ON roles(is_system);

-- ── ROLE_PERMISSIONS junction ────────────────────────────────
CREATE TABLE role_permissions (
    role_id       UUID NOT NULL REFERENCES roles(id)       ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);

-- ── USERS (platform + tenant admins share this table in hcm) ─
CREATE TABLE users (
    id                     UUID          PRIMARY KEY,
    tenant_id              VARCHAR(100),
    branch_id              UUID,
    version                BIGINT        NOT NULL DEFAULT 0,
    status                 VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted             BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by             VARCHAR(100),
    deleted_at             TIMESTAMP,
    created_by             VARCHAR(100),
    updated_by             VARCHAR(100),
    created_at             TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMP     NOT NULL DEFAULT NOW(),

    tenant_fk              UUID          REFERENCES tenants(id) ON DELETE CASCADE,
    employee_fk            UUID,
    email                  VARCHAR(255)  UNIQUE NOT NULL,
    password_hash          VARCHAR(255),
    first_name             VARCHAR(100)  NOT NULL,
    last_name              VARCHAR(100)  NOT NULL,
    phone                  VARCHAR(20),
    side                   VARCHAR(20)   NOT NULL,
    user_status            VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_first_login         BOOLEAN       NOT NULL DEFAULT FALSE,
    email_verified         BOOLEAN       NOT NULL DEFAULT FALSE,
    email_verified_at      TIMESTAMP,
    mfa_enabled            BOOLEAN       NOT NULL DEFAULT FALSE,
    mfa_method             VARCHAR(20)   NOT NULL DEFAULT 'EMAIL',
    mfa_secret             VARCHAR(100),
    mfa_setup_pending      BOOLEAN       NOT NULL DEFAULT FALSE,
    backup_codes_json      TEXT,
    failed_login_attempts  INTEGER       NOT NULL DEFAULT 0,
    locked_until           TIMESTAMP,
    password_changed_at    TIMESTAMP,
    password_expires_at    TIMESTAMP,
    last_login_at          TIMESTAMP,
    token_version          BIGINT        NOT NULL DEFAULT 0
);

CREATE INDEX idx_users_tenant_fk    ON users(tenant_fk);
CREATE INDEX idx_users_email        ON users(email);
CREATE INDEX idx_users_side         ON users(side);
CREATE INDEX idx_users_user_status  ON users(user_status);

-- ── USER_ROLES junction ──────────────────────────────────────
CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, role_id)
);

-- ── OTP_TOKENS ───────────────────────────────────────────────
CREATE TABLE otp_tokens (
    id           UUID          PRIMARY KEY,
    tenant_id    VARCHAR(100),
    branch_id    UUID,
    version      BIGINT        NOT NULL DEFAULT 0,
    status       VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted   BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by   VARCHAR(100),
    deleted_at   TIMESTAMP,
    created_by   VARCHAR(100),
    updated_by   VARCHAR(100),
    created_at   TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMP     NOT NULL DEFAULT NOW(),

    user_id      UUID          NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    code_hash    VARCHAR(64)   NOT NULL,
    purpose      VARCHAR(30)   NOT NULL,
    expires_at   TIMESTAMP     NOT NULL,
    used         BOOLEAN       NOT NULL DEFAULT FALSE,
    attempts     INTEGER       NOT NULL DEFAULT 0
);

CREATE INDEX idx_otp_user_purpose      ON otp_tokens(user_id, purpose);
CREATE INDEX idx_otp_expires_at        ON otp_tokens(expires_at);
CREATE INDEX idx_otp_user_purpose_used ON otp_tokens(user_id, purpose) WHERE used = FALSE;

-- ── REFRESH_TOKENS ───────────────────────────────────────────
CREATE TABLE refresh_tokens (
    id            UUID          PRIMARY KEY,
    tenant_id     VARCHAR(100),
    branch_id     UUID,
    version       BIGINT        NOT NULL DEFAULT 0,
    status        VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by    VARCHAR(100),
    deleted_at    TIMESTAMP,
    created_by    VARCHAR(100),
    updated_by    VARCHAR(100),
    created_at    TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP     NOT NULL DEFAULT NOW(),

    user_id       UUID          NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash    VARCHAR(64)   UNIQUE NOT NULL,
    expires_at    TIMESTAMP     NOT NULL,
    revoked       BOOLEAN       NOT NULL DEFAULT FALSE,
    user_agent    VARCHAR(500),
    ip_address    VARCHAR(45),
    last_used_at  TIMESTAMP
);

CREATE INDEX idx_refresh_token_user_revoked ON refresh_tokens(user_id, revoked);

-- ── LOGIN_ATTEMPTS ───────────────────────────────────────────
CREATE TABLE login_attempts (
    id              UUID          PRIMARY KEY,
    tenant_id       VARCHAR(100),
    branch_id       UUID,
    version         BIGINT        NOT NULL DEFAULT 0,
    status          VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted      BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by      VARCHAR(100),
    deleted_at      TIMESTAMP,
    created_by      VARCHAR(100),
    updated_by      VARCHAR(100),
    created_at      TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP     NOT NULL DEFAULT NOW(),

    user_id         UUID          REFERENCES users(id) ON DELETE SET NULL,
    email           VARCHAR(255)  NOT NULL,
    side            VARCHAR(20)   NOT NULL,
    success         BOOLEAN       NOT NULL,
    failure_reason  VARCHAR(100),
    ip_address      VARCHAR(45),
    user_agent      VARCHAR(500)
);

CREATE INDEX idx_login_attempts_email_created ON login_attempts(email, created_at DESC);
CREATE INDEX idx_login_attempts_ip_created    ON login_attempts(ip_address, created_at DESC);
CREATE INDEX idx_login_attempts_user_created  ON login_attempts(user_id, created_at DESC);

-- ── AUDIT_LOGS (append-only per spec §34) ────────────────────
CREATE TABLE audit_logs (
    id             UUID          PRIMARY KEY,
    tenant_id      VARCHAR(100),
    branch_id      UUID,
    version        BIGINT        NOT NULL DEFAULT 0,
    status         VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted     BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by     VARCHAR(100),
    deleted_at     TIMESTAMP,
    created_by     VARCHAR(100),
    updated_by     VARCHAR(100),
    created_at     TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMP     NOT NULL DEFAULT NOW(),

    tenant_fk      UUID          REFERENCES tenants(id) ON DELETE SET NULL,
    user_id        UUID          REFERENCES users(id)   ON DELETE SET NULL,
    actor_email    VARCHAR(255),
    action         VARCHAR(60)   NOT NULL,
    resource_type  VARCHAR(60),
    resource_id    VARCHAR(100),
    ip_address     VARCHAR(45),
    user_agent     VARCHAR(500),
    metadata_json  TEXT
);

CREATE INDEX idx_audit_tenant_created ON audit_logs(tenant_fk, created_at DESC);
CREATE INDEX idx_audit_user_created   ON audit_logs(user_id,   created_at DESC);
CREATE INDEX idx_audit_action_created ON audit_logs(action,    created_at DESC);

-- ── EMAIL_OUTBOX ─────────────────────────────────────────────
CREATE TABLE email_outbox (
    id              UUID          PRIMARY KEY,
    tenant_id       VARCHAR(100),
    branch_id       UUID,
    version         BIGINT        NOT NULL DEFAULT 0,
    status          VARCHAR(30)   NOT NULL DEFAULT 'ACTIVE',
    is_deleted      BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by      VARCHAR(100),
    deleted_at      TIMESTAMP,
    created_by      VARCHAR(100),
    updated_by      VARCHAR(100),
    created_at      TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP     NOT NULL DEFAULT NOW(),

    tenant_fk       UUID          REFERENCES tenants(id) ON DELETE SET NULL,
    to_address      VARCHAR(320)  NOT NULL,
    cc_addresses    TEXT,
    bcc_addresses   TEXT,
    from_address    VARCHAR(320)  NOT NULL,
    from_name       VARCHAR(200),
    reply_to        VARCHAR(320),
    template_name   VARCHAR(100)  NOT NULL,
    subject         VARCHAR(500)  NOT NULL,
    body_html       TEXT          NOT NULL,
    body_text       TEXT,
    variables_json  TEXT,
    logo_s3_key     VARCHAR(500),
    email_status    VARCHAR(20)   NOT NULL DEFAULT 'QUEUED',
    attempts        INTEGER       NOT NULL DEFAULT 0,
    max_attempts    INTEGER       NOT NULL DEFAULT 5,
    next_attempt_at TIMESTAMP,
    last_attempt_at TIMESTAMP,
    sent_at         TIMESTAMP,
    last_error      TEXT
);

CREATE INDEX idx_email_outbox_status_next
    ON email_outbox(email_status, next_attempt_at)
    WHERE email_status IN ('QUEUED', 'RETRY');
CREATE INDEX idx_email_outbox_tenant     ON email_outbox(tenant_fk);
CREATE INDEX idx_email_outbox_created_at ON email_outbox(created_at DESC);

-- ── ACTION_CODES (extensible action-verb catalog, spec §7) ───
CREATE TABLE action_codes (
    id          UUID          PRIMARY KEY,
    code        VARCHAR(50)   NOT NULL UNIQUE,
    name        VARCHAR(200),
    is_active   BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP     NOT NULL DEFAULT NOW()
);

-- ── MODULE_REGISTRY (read-through cache of Billing modules) ──
CREATE TABLE module_registry (
    module_code     VARCHAR(100) PRIMARY KEY,
    display_name    VARCHAR(200),
    owning_service  VARCHAR(100),
    synced_at       TIMESTAMP
);

-- ── PLATFORM_ROLES (spec §1.4 / §A.16) ───────────────────────
CREATE TABLE platform_roles (
    id          UUID          PRIMARY KEY,
    name        VARCHAR(200)  NOT NULL,
    code        VARCHAR(100)  NOT NULL UNIQUE,
    description TEXT,
    is_system   BOOLEAN       NOT NULL DEFAULT TRUE,
    is_deleted  BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP     NOT NULL DEFAULT NOW(),
    version     BIGINT        NOT NULL DEFAULT 0
);

-- ── PLATFORM_ROLE_PERMISSIONS (Hibernate @JoinTable-managed) ─
CREATE TABLE platform_role_permissions (
    platform_role_id UUID NOT NULL REFERENCES platform_roles(id) ON DELETE CASCADE,
    permission_id    UUID NOT NULL REFERENCES permissions(id)    ON DELETE CASCADE,
    PRIMARY KEY (platform_role_id, permission_id)
);

-- ── PLATFORM_USERS (spec §1.4) ───────────────────────────────
CREATE TABLE platform_users (
    id                  UUID          PRIMARY KEY,
    email               VARCHAR(255)  NOT NULL UNIQUE,
    password_hash       VARCHAR(255)  NOT NULL,
    first_name          VARCHAR(100),
    last_name           VARCHAR(100),
    status              VARCHAR(50)   NOT NULL DEFAULT 'ACTIVE',
    is_first_login      BOOLEAN       NOT NULL DEFAULT TRUE,
    mfa_enabled         BOOLEAN       NOT NULL DEFAULT FALSE,
    failed_login_count  INTEGER       NOT NULL DEFAULT 0,
    locked_at           TIMESTAMP,
    last_login_at       TIMESTAMP,
    is_deleted          BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_by          VARCHAR(100),
    deleted_at          TIMESTAMP,
    created_by          VARCHAR(100),
    updated_by          VARCHAR(100),
    created_at          TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP     NOT NULL DEFAULT NOW(),
    version             BIGINT        NOT NULL DEFAULT 0
);

-- ── PLATFORM_USER_ROLES (Hibernate @JoinTable-managed) ───────
CREATE TABLE platform_user_roles (
    platform_user_id UUID NOT NULL REFERENCES platform_users(id) ON DELETE CASCADE,
    platform_role_id UUID NOT NULL REFERENCES platform_roles(id) ON DELETE CASCADE,
    PRIMARY KEY (platform_user_id, platform_role_id)
);

-- ── IMPERSONATION_AUDIT (append-only, spec §A.4) ─────────────
CREATE TABLE impersonation_audit (
    id                              UUID          PRIMARY KEY,
    impersonator_platform_user_id   UUID          NOT NULL,
    target_user_id                  UUID          NOT NULL,
    target_tenant_id                VARCHAR(100)  NOT NULL,
    reason                          TEXT          NOT NULL,
    session_token_jti               VARCHAR(200),
    started_at                      TIMESTAMP     NOT NULL DEFAULT NOW(),
    ended_at                        TIMESTAMP,
    ip_address                      VARCHAR(50)
);
CREATE INDEX ix_impersonation_audit_impersonator
    ON impersonation_audit(impersonator_platform_user_id, started_at DESC);
CREATE INDEX ix_impersonation_audit_target
    ON impersonation_audit(target_user_id, started_at DESC);

-- ── MFA_CREDENTIALS (platform-side; per-tenant copy in tenant migration) ──
CREATE TABLE mfa_credentials (
    id                    UUID          PRIMARY KEY,
    tenant_id             VARCHAR(100),
    user_id               UUID          NOT NULL UNIQUE,
    totp_secret_encrypted VARCHAR(500)  NOT NULL,
    backup_codes_hash     JSONB,
    enabled_at            TIMESTAMP,
    disabled_at           TIMESTAMP,
    created_at            TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP     NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_mfa_credentials_tenant ON mfa_credentials(tenant_id);

-- ── SSO_CONFIGURATIONS (Enterprise-plan gated) ───────────────
CREATE TABLE sso_configurations (
    id                       UUID          PRIMARY KEY,
    tenant_id                VARCHAR(100)  NOT NULL UNIQUE,
    provider_type            VARCHAR(20),
    metadata_url             VARCHAR(500),
    client_id                VARCHAR(300),
    client_secret_encrypted  VARCHAR(500),
    is_enabled               BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at               TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMP     NOT NULL DEFAULT NOW()
);
