-- ─────────────────────────────────────────────────────────────────────────
-- Per-tenant auth schema. Runs against each company_{code} schema once,
-- on TENANT_CREATED, via AuthTenantProvisioner.
--
-- Spec ref: SECTION 14 (auth_db, per-tenant tables: users, roles, permissions,
-- role_permissions, user_roles, sessions, login_history, password_reset_tokens,
-- otp_tokens). ADR-0001 mandates UUID v7 as the sole PK.
-- ─────────────────────────────────────────────────────────────────────────

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ─── roles ──────────────────────────────────────────────────────────────
CREATE TABLE roles (
    id            UUID PRIMARY KEY,
    tenant_id     VARCHAR(100) NOT NULL,
    branch_id     UUID,
    name          VARCHAR(200) NOT NULL,
    code          VARCHAR(100) NOT NULL,
    description   TEXT,
    is_system     BOOLEAN     NOT NULL DEFAULT FALSE,

    status        VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    is_deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    deleted_by    VARCHAR(100),
    deleted_at    TIMESTAMP,
    version       BIGINT      NOT NULL DEFAULT 0,
    created_by    VARCHAR(100) NOT NULL,
    updated_by    VARCHAR(100),
    created_at    TIMESTAMP   NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP   NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, code)
);
CREATE INDEX idx_roles_tenant ON roles(tenant_id) WHERE is_deleted = FALSE;

-- ─── permissions (per-tenant copy seeded from a master list at creation) ─
CREATE TABLE permissions (
    id            UUID PRIMARY KEY,
    tenant_id     VARCHAR(100),
    branch_id     UUID,
    module_code   VARCHAR(100) NOT NULL,
    action_code   VARCHAR(100) NOT NULL,
    name          VARCHAR(200) NOT NULL,
    description   TEXT,
    is_active     BOOLEAN     NOT NULL DEFAULT TRUE,

    status        VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    is_deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    deleted_by    VARCHAR(100),
    deleted_at    TIMESTAMP,
    version       BIGINT      NOT NULL DEFAULT 0,
    created_by    VARCHAR(100) NOT NULL,
    updated_by    VARCHAR(100),
    created_at    TIMESTAMP   NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP   NOT NULL DEFAULT NOW(),
    UNIQUE (module_code, action_code)
);

-- ─── role_permissions junction ──────────────────────────────────────────
CREATE TABLE role_permissions (
    id            UUID PRIMARY KEY,
    role_id       UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    granted       BOOLEAN NOT NULL DEFAULT TRUE,
    created_by    VARCHAR(100) NOT NULL,
    created_at    TIMESTAMP NOT NULL DEFAULT NOW(),
    UNIQUE (role_id, permission_id)
);

-- ─── users (spec section 14) ────────────────────────────────────────────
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

    tenant_fk              UUID,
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
CREATE INDEX idx_users_tenant_fk_del  ON users(tenant_fk) WHERE is_deleted = FALSE;
CREATE INDEX idx_users_employee_fk    ON users(employee_fk) WHERE employee_fk IS NOT NULL;
CREATE INDEX idx_users_side           ON users(side);
CREATE INDEX idx_users_user_status    ON users(user_status);

-- ─── user_roles junction ────────────────────────────────────────────────
CREATE TABLE user_roles (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id    UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    branch_id  UUID,
    granted_by VARCHAR(100) NOT NULL,
    granted_at TIMESTAMP NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, role_id)
);

-- ─── refresh_tokens ─────────────────────────────────────────────────────
CREATE TABLE refresh_tokens (
    id           UUID PRIMARY KEY,
    user_id      UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash   VARCHAR(255) NOT NULL UNIQUE,
    user_agent   VARCHAR(500),
    ip_address   VARCHAR(64),
    issued_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMP,
    expires_at   TIMESTAMP    NOT NULL,
    revoked      BOOLEAN      NOT NULL DEFAULT FALSE,
    revoked_at   TIMESTAMP,
    created_by   VARCHAR(100) NOT NULL,
    created_at   TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_refresh_user ON refresh_tokens(user_id);

-- ─── otp_tokens (signup verification, MFA email codes) ──────────────────
CREATE TABLE otp_tokens (
    id         UUID PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    otp_code   VARCHAR(6)   NOT NULL,
    purpose    VARCHAR(30)  NOT NULL,                          -- SIGNUP, PASSWORD_RESET, MFA, EMAIL_CHANGE
    expires_at TIMESTAMP    NOT NULL,
    used       BOOLEAN      NOT NULL DEFAULT FALSE,
    used_at    TIMESTAMP,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by VARCHAR(100) NOT NULL
);
CREATE INDEX idx_otp_user_purpose ON otp_tokens(user_id, purpose);

-- ─── password_reset_tokens ──────────────────────────────────────────────
CREATE TABLE password_reset_tokens (
    id          UUID PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash  VARCHAR(255) NOT NULL UNIQUE,
    expires_at  TIMESTAMP    NOT NULL,
    used        BOOLEAN      NOT NULL DEFAULT FALSE,
    used_at     TIMESTAMP,
    requested_ip VARCHAR(64),
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(100) NOT NULL
);
CREATE INDEX idx_prt_user ON password_reset_tokens(user_id);

-- ─── sessions (active sessions; Redis is the cache, DB is the history) ──
CREATE TABLE sessions (
    id            UUID PRIMARY KEY,
    user_id       UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_agent    VARCHAR(500),
    ip_address    VARCHAR(64),
    issued_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    last_seen_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    expires_at    TIMESTAMP    NOT NULL,
    revoked       BOOLEAN      NOT NULL DEFAULT FALSE,
    revoked_at    TIMESTAMP,
    revoke_reason VARCHAR(100)
);
CREATE INDEX idx_sessions_user ON sessions(user_id, revoked, expires_at);

-- ─── login_history ──────────────────────────────────────────────────────
CREATE TABLE login_history (
    id           UUID PRIMARY KEY,
    user_id      UUID,                                        -- nullable: failed attempts before user resolved
    email        VARCHAR(255),
    ip_address   VARCHAR(64),
    user_agent   VARCHAR(500),
    success      BOOLEAN      NOT NULL,
    failure_reason VARCHAR(200),
    occurred_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_login_history_user ON login_history(user_id, occurred_at DESC);
CREATE INDEX idx_login_history_email ON login_history(email, occurred_at DESC);

-- ─── mfa_setup (TOTP secret + backup codes, per user) ───────────────────
CREATE TABLE mfa_setup (
    id                 UUID PRIMARY KEY,
    user_id            UUID         NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    secret             VARCHAR(255) NOT NULL,                 -- encrypted at app layer
    setup_pending      BOOLEAN      NOT NULL DEFAULT TRUE,
    backup_codes_json  TEXT,
    enabled_at         TIMESTAMP,
    last_used_at       TIMESTAMP,
    created_at         TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- ─── sso_configurations (per-tenant, Enterprise-plan gated) ─────────────
CREATE TABLE IF NOT EXISTS sso_configurations (
    id                       UUID PRIMARY KEY,
    tenant_id                VARCHAR(100) NOT NULL UNIQUE,
    provider_type            VARCHAR(20),           -- SAML, OIDC
    metadata_url             VARCHAR(500),
    client_id                VARCHAR(300),
    client_secret_encrypted  VARCHAR(500),
    is_enabled               BOOLEAN NOT NULL DEFAULT FALSE,
    created_at               TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMP NOT NULL DEFAULT NOW()
);

-- ─── mfa_credentials (per-user, separate from users table) ──────────────
CREATE TABLE IF NOT EXISTS mfa_credentials (
    id                    UUID PRIMARY KEY,
    tenant_id             VARCHAR(100),
    user_id               UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    totp_secret_encrypted VARCHAR(500) NOT NULL,
    backup_codes_hash     JSONB,
    enabled_at            TIMESTAMP,
    disabled_at           TIMESTAMP,
    created_at            TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP NOT NULL DEFAULT NOW()
);
