-- ============================================================
-- V2__update_to_long_pk_uuid_v7.sql
-- Changes:
--   1. All PKs changed from UUID to BIGSERIAL (Long)
--   2. All FKs changed from UUID to BIGINT
--   3. Added uuid column (UUID v7) as external identifier
--   4. Added index on expires_at for OTP cleanup performance
-- ============================================================

SET search_path TO hcm;

-- Drop existing tables (order matters — child tables first)
DROP TABLE IF EXISTS refresh_tokens   CASCADE;
DROP TABLE IF EXISTS otp_tokens       CASCADE;
DROP TABLE IF EXISTS user_roles       CASCADE;
DROP TABLE IF EXISTS role_permissions CASCADE;
DROP TABLE IF EXISTS users            CASCADE;
DROP TABLE IF EXISTS permissions      CASCADE;
DROP TABLE IF EXISTS roles            CASCADE;
DROP TABLE IF EXISTS tenants          CASCADE;

-- ── TENANTS ──────────────────────────────────────────────────
CREATE TABLE tenants (
    id            BIGSERIAL    PRIMARY KEY,
    uuid          UUID         UNIQUE NOT NULL,
    name          VARCHAR(200) NOT NULL,
    slug          VARCHAR(100) UNIQUE NOT NULL,
    email         VARCHAR(255) UNIQUE NOT NULL,
    phone         VARCHAR(20),
    logo_url      VARCHAR(500),
    status        VARCHAR(20)  NOT NULL DEFAULT 'TRIAL',
    plan          VARCHAR(30)  NOT NULL DEFAULT 'TRIAL',
    trial_ends_at TIMESTAMP,
    created_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by    VARCHAR(100),
    updated_by    VARCHAR(100)
);

-- ── ROLES ────────────────────────────────────────────────────
CREATE TABLE roles (
    id          BIGSERIAL    PRIMARY KEY,
    uuid        UUID         UNIQUE NOT NULL,
    name        VARCHAR(50)  UNIQUE NOT NULL,
    description VARCHAR(200),
    is_system   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100)
);

-- ── PERMISSIONS ──────────────────────────────────────────────
CREATE TABLE permissions (
    id          BIGSERIAL    PRIMARY KEY,
    uuid        UUID         UNIQUE NOT NULL,
    name        VARCHAR(100) UNIQUE NOT NULL,
    module      VARCHAR(50)  NOT NULL,
    description VARCHAR(200),
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100)
);

-- ── ROLE_PERMISSIONS ─────────────────────────────────────────
CREATE TABLE role_permissions (
    role_id       BIGINT NOT NULL REFERENCES roles(id)       ON DELETE CASCADE,
    permission_id BIGINT NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);

-- ── USERS ────────────────────────────────────────────────────
CREATE TABLE users (
    id             BIGSERIAL    PRIMARY KEY,
    uuid           UUID         UNIQUE NOT NULL,
    tenant_id      BIGINT       REFERENCES tenants(id) ON DELETE CASCADE,
    email          VARCHAR(255) UNIQUE NOT NULL,
    first_name     VARCHAR(100) NOT NULL,
    last_name      VARCHAR(100) NOT NULL,
    phone          VARCHAR(20),
    side           VARCHAR(20)  NOT NULL,
    status         VARCHAR(30)  NOT NULL DEFAULT 'ACTIVE',
    email_verified BOOLEAN      NOT NULL DEFAULT FALSE,
    last_login_at  TIMESTAMP,
    created_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by     VARCHAR(100),
    updated_by     VARCHAR(100)
);

-- ── USER_ROLES ───────────────────────────────────────────────
CREATE TABLE user_roles (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id BIGINT NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, role_id)
);

-- ── OTP_TOKENS ───────────────────────────────────────────────
CREATE TABLE otp_tokens (
    id         BIGSERIAL   PRIMARY KEY,
    uuid       UUID        UNIQUE NOT NULL,
    user_id    BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    otp_code   VARCHAR(6)  NOT NULL,
    purpose    VARCHAR(30) NOT NULL,
    expires_at TIMESTAMP   NOT NULL,
    used       BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP   NOT NULL DEFAULT NOW()
);

-- ── REFRESH_TOKENS ───────────────────────────────────────────
CREATE TABLE refresh_tokens (
    id          BIGSERIAL    PRIMARY KEY,
    uuid        UUID         UNIQUE NOT NULL,
    user_id     BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token       VARCHAR(500) UNIQUE NOT NULL,
    expires_at  TIMESTAMP    NOT NULL,
    revoked     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100)
);

-- ── INDEXES ──────────────────────────────────────────────────
CREATE INDEX idx_tenants_uuid          ON tenants(uuid);
CREATE INDEX idx_tenants_slug          ON tenants(slug);

CREATE INDEX idx_users_uuid            ON users(uuid);
CREATE INDEX idx_users_email           ON users(email);
CREATE INDEX idx_users_tenant_id       ON users(tenant_id);
CREATE INDEX idx_users_side            ON users(side);
CREATE INDEX idx_users_status          ON users(status);

CREATE INDEX idx_roles_uuid            ON roles(uuid);
CREATE INDEX idx_permissions_uuid      ON permissions(uuid);

CREATE INDEX idx_otp_uuid              ON otp_tokens(uuid);
CREATE INDEX idx_otp_user_purpose      ON otp_tokens(user_id, purpose);
CREATE INDEX idx_otp_expires_at        ON otp_tokens(expires_at);  -- OTP cleanup

CREATE INDEX idx_refresh_uuid          ON refresh_tokens(uuid);
CREATE INDEX idx_refresh_token_value   ON refresh_tokens(token);
CREATE INDEX idx_refresh_token_user    ON refresh_tokens(user_id);

-- ── SEED ROLES ───────────────────────────────────────────────
INSERT INTO roles (uuid, name, description, is_system) VALUES
    (gen_random_uuid(), 'ROLE_SUPER_ADMIN',    'Platform owner - full access',           TRUE),
    (gen_random_uuid(), 'ROLE_PRODUCT_MANAGER','Platform team member',                   TRUE),
    (gen_random_uuid(), 'ROLE_ORG_ADMIN',      'Company owner - full org control',       TRUE),
    (gen_random_uuid(), 'ROLE_HR_ADMIN',       'Senior HR - policy and team management', TRUE),
    (gen_random_uuid(), 'ROLE_HR_EXECUTIVE',   'Day-to-day HR operations',               TRUE),
    (gen_random_uuid(), 'ROLE_PAYROLL_ADMIN',  'Salary processing and compliance',       TRUE),
    (gen_random_uuid(), 'ROLE_FINANCE_ADMIN',  'Budget approvals and expense reports',   TRUE),
    (gen_random_uuid(), 'ROLE_MANAGER',        'Team lead - leave and perf approvals',   TRUE),
    (gen_random_uuid(), 'ROLE_RECRUITER',      'Hiring pipeline management',             TRUE),
    (gen_random_uuid(), 'ROLE_EMPLOYEE',       'Self-service employee access',           TRUE);

-- ── SEED PERMISSIONS ─────────────────────────────────────────
INSERT INTO permissions (uuid, name, module, description) VALUES
    (gen_random_uuid(), 'MANAGE_TENANTS',       'PLATFORM',    'Create and manage organizations'),
    (gen_random_uuid(), 'MANAGE_BILLING',       'PLATFORM',    'Manage subscription and billing'),
    (gen_random_uuid(), 'VIEW_PLATFORM_STATS',  'PLATFORM',    'View global analytics'),
    (gen_random_uuid(), 'MANAGE_ORG',           'ORG',         'Configure org settings'),
    (gen_random_uuid(), 'MANAGE_DEPARTMENTS',   'ORG',         'Create and manage departments'),
    (gen_random_uuid(), 'MANAGE_USERS',         'ORG',         'Create and deactivate users'),
    (gen_random_uuid(), 'VIEW_ALL_EMPLOYEES',   'EMPLOYEE',    'View all employee records'),
    (gen_random_uuid(), 'MANAGE_EMPLOYEES',     'EMPLOYEE',    'Create update archive employees'),
    (gen_random_uuid(), 'VIEW_OWN_PROFILE',     'EMPLOYEE',    'View own profile'),
    (gen_random_uuid(), 'UPDATE_OWN_PROFILE',   'EMPLOYEE',    'Update own details'),
    (gen_random_uuid(), 'MARK_ATTENDANCE',      'ATTENDANCE',  'Check in and out'),
    (gen_random_uuid(), 'VIEW_TEAM_ATTENDANCE', 'ATTENDANCE',  'View team attendance'),
    (gen_random_uuid(), 'MANAGE_ATTENDANCE',    'ATTENDANCE',  'Edit attendance entries'),
    (gen_random_uuid(), 'APPLY_LEAVE',          'LEAVE',       'Submit leave requests'),
    (gen_random_uuid(), 'APPROVE_LEAVE',        'LEAVE',       'Approve or reject leave'),
    (gen_random_uuid(), 'MANAGE_LEAVE_POLICY',  'LEAVE',       'Define leave types and policies'),
    (gen_random_uuid(), 'VIEW_TEAM_LEAVE',      'LEAVE',       'View team leave calendar'),
    (gen_random_uuid(), 'VIEW_OWN_PAYSLIP',     'PAYROLL',     'View own payslips'),
    (gen_random_uuid(), 'RUN_PAYROLL',          'PAYROLL',     'Execute monthly payroll'),
    (gen_random_uuid(), 'MANAGE_SALARY',        'PAYROLL',     'Configure salary structures'),
    (gen_random_uuid(), 'VIEW_PAYROLL_REPORTS', 'PAYROLL',     'View salary expense reports'),
    (gen_random_uuid(), 'APPROVE_EXPENSES',     'FINANCE',     'Approve expense claims'),
    (gen_random_uuid(), 'VIEW_BUDGET_REPORTS',  'FINANCE',     'View budget and expense reports'),
    (gen_random_uuid(), 'POST_JOBS',            'RECRUITMENT', 'Create and publish job postings'),
    (gen_random_uuid(), 'MANAGE_CANDIDATES',    'RECRUITMENT', 'Track and update candidates'),
    (gen_random_uuid(), 'SCHEDULE_INTERVIEWS',  'RECRUITMENT', 'Schedule interviews'),
    (gen_random_uuid(), 'VIEW_OWN_PERFORMANCE', 'PERFORMANCE', 'View own goals and feedback'),
    (gen_random_uuid(), 'CONDUCT_REVIEWS',      'PERFORMANCE', 'Submit performance reviews'),
    (gen_random_uuid(), 'MANAGE_APPRAISALS',    'PERFORMANCE', 'Run appraisal cycles'),
    (gen_random_uuid(), 'VIEW_ORG_REPORTS',     'REPORTS',     'Access org level analytics');

-- Super Admin gets ALL permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'ROLE_SUPER_ADMIN';

-- Org Admin
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r
JOIN permissions p ON p.name IN (
    'MANAGE_ORG','MANAGE_DEPARTMENTS','MANAGE_USERS',
    'VIEW_ALL_EMPLOYEES','MANAGE_EMPLOYEES',
    'VIEW_TEAM_ATTENDANCE','MANAGE_ATTENDANCE',
    'APPROVE_LEAVE','MANAGE_LEAVE_POLICY','VIEW_TEAM_LEAVE',
    'RUN_PAYROLL','MANAGE_SALARY','VIEW_PAYROLL_REPORTS',
    'APPROVE_EXPENSES','VIEW_BUDGET_REPORTS',
    'POST_JOBS','MANAGE_CANDIDATES','SCHEDULE_INTERVIEWS',
    'MANAGE_APPRAISALS','VIEW_ORG_REPORTS'
) WHERE r.name = 'ROLE_ORG_ADMIN';

-- HR Admin
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r
JOIN permissions p ON p.name IN (
    'VIEW_ALL_EMPLOYEES','MANAGE_EMPLOYEES',
    'VIEW_TEAM_ATTENDANCE','MANAGE_ATTENDANCE',
    'APPROVE_LEAVE','MANAGE_LEAVE_POLICY','VIEW_TEAM_LEAVE',
    'POST_JOBS','MANAGE_CANDIDATES','SCHEDULE_INTERVIEWS',
    'MANAGE_APPRAISALS','VIEW_ORG_REPORTS'
) WHERE r.name = 'ROLE_HR_ADMIN';

-- HR Executive
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r
JOIN permissions p ON p.name IN (
    'VIEW_ALL_EMPLOYEES','MANAGE_EMPLOYEES',
    'VIEW_TEAM_ATTENDANCE','VIEW_TEAM_LEAVE',
    'MANAGE_CANDIDATES','SCHEDULE_INTERVIEWS'
) WHERE r.name = 'ROLE_HR_EXECUTIVE';

-- Payroll Admin
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r
JOIN permissions p ON p.name IN (
    'VIEW_ALL_EMPLOYEES','RUN_PAYROLL','MANAGE_SALARY','VIEW_PAYROLL_REPORTS'
) WHERE r.name = 'ROLE_PAYROLL_ADMIN';

-- Finance Admin
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r
JOIN permissions p ON p.name IN (
    'APPROVE_EXPENSES','VIEW_BUDGET_REPORTS','VIEW_PAYROLL_REPORTS'
) WHERE r.name = 'ROLE_FINANCE_ADMIN';

-- Manager
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r
JOIN permissions p ON p.name IN (
    'VIEW_TEAM_ATTENDANCE','APPROVE_LEAVE',
    'VIEW_TEAM_LEAVE','CONDUCT_REVIEWS','SCHEDULE_INTERVIEWS'
) WHERE r.name = 'ROLE_MANAGER';

-- Recruiter
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r
JOIN permissions p ON p.name IN (
    'POST_JOBS','MANAGE_CANDIDATES','SCHEDULE_INTERVIEWS'
) WHERE r.name = 'ROLE_RECRUITER';

-- Employee
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r
JOIN permissions p ON p.name IN (
    'MARK_ATTENDANCE','APPLY_LEAVE','VIEW_OWN_PAYSLIP',
    'VIEW_OWN_PROFILE','UPDATE_OWN_PROFILE','VIEW_OWN_PERFORMANCE'
) WHERE r.name = 'ROLE_EMPLOYEE';