-- V4__create_sys_module.sql
-- Phase 2 platform users and application settings.
-- These tables are platform-owned, not tenant-owned, and therefore do not
-- receive tenant RLS policies.

CREATE TABLE polar_sys.sys_platform_users (
    platform_user_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    email            VARCHAR(255) NOT NULL,
    password_hash    VARCHAR(100) NOT NULL,
    display_name     VARCHAR(150) NOT NULL,
    status           SMALLINT     NOT NULL DEFAULT 1,
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by       UUID         NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by       UUID         NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by       UUID,
    deleted_at       TIMESTAMPTZ,
    row_version      BIGINT       NOT NULL DEFAULT 1,
    remarks          TEXT,
    CONSTRAINT pk_sys_platform_users PRIMARY KEY (platform_user_id),
    CONSTRAINT ck_sys_platform_users_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_platform_users_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_platform_users_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_platform_users_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_sys_platform_users_email
    ON polar_sys.sys_platform_users (lower(email))
    WHERE is_deleted = FALSE;

CREATE TABLE polar_sys.sys_app_settings (
    setting_id    UUID         NOT NULL DEFAULT gen_random_uuid(),
    setting_key   VARCHAR(100) NOT NULL,
    setting_value JSONB,
    description   VARCHAR(255),
    status        SMALLINT     NOT NULL DEFAULT 1,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by    UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by    UUID         NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by    UUID,
    deleted_at    TIMESTAMPTZ,
    row_version   BIGINT       NOT NULL DEFAULT 1,
    remarks       TEXT,
    CONSTRAINT pk_sys_app_settings PRIMARY KEY (setting_id),
    CONSTRAINT ck_sys_app_settings_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_app_settings_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_app_settings_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_app_settings_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_sys_app_settings_key
    ON polar_sys.sys_app_settings (setting_key)
    WHERE is_deleted = FALSE;

-- SECURITY: This is a non-credential placeholder. Never replace it with a real
-- password in a migration or commit. A real platform administrator credential
-- must be provisioned at runtime through an approved secure process before the
-- prod profile will start. PlatformAdminSeedGuard refuses to boot in prod while
-- this placeholder value is still present.
INSERT INTO polar_sys.sys_platform_users
    (platform_user_id, email, password_hash, display_name, created_by, updated_by)
VALUES
    ('00000000-0000-0000-0000-000000000301',
     'platform.admin@polar.local',
     'CHANGE_ME_AT_RUNTIME',
     'Platform Administrator',
     '00000000-0000-0000-0000-000000000000',
     '00000000-0000-0000-0000-000000000000');

COMMENT ON COLUMN polar_sys.sys_platform_users.password_hash IS
    'BCrypt hash. The seeded CHANGE_ME_AT_RUNTIME value is a deliberate placeholder, not a credential. Prod startup fails while it remains.';
