-- V2__create_tenant_module.sql
-- Phase 2 tenant registry and tenant-owned identity tables.
-- The polar_tenant schema itself is created in V1 and must not be recreated.

CREATE TABLE polar_tenant.tenant_tenants (
    tenant_id       UUID         NOT NULL DEFAULT gen_random_uuid(),
    slug            VARCHAR(60)  NOT NULL,
    legal_name      VARCHAR(255) NOT NULL,
    display_name    VARCHAR(200) NOT NULL,
    business_email  VARCHAR(255) NOT NULL,
    contact_person  VARCHAR(150) NOT NULL,
    contact_number  VARCHAR(30)  NOT NULL,
    status          SMALLINT     NOT NULL DEFAULT 1,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by      UUID         NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by      UUID,
    deleted_at      TIMESTAMPTZ,
    row_version     BIGINT       NOT NULL DEFAULT 1,
    remarks         TEXT,
    CONSTRAINT pk_tenant_tenants PRIMARY KEY (tenant_id),
    CONSTRAINT ck_tenant_tenants_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_tenant_tenants_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_tenant_tenants_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_tenant_tenants_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_tenant_tenants_slug_lower CHECK (slug = lower(slug)),
    CONSTRAINT ck_tenant_tenants_slug_format CHECK (slug ~ '^[a-z0-9]([a-z0-9-]*[a-z0-9])?$'),
    CONSTRAINT ck_tenant_tenants_slug_length CHECK (char_length(slug) BETWEEN 3 AND 60)
);

CREATE UNIQUE INDEX uq_tenant_tenants_slug
    ON polar_tenant.tenant_tenants (slug);

CREATE TABLE polar_tenant.tenant_users (
    tenant_user_id  UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL,
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,
    display_name    VARCHAR(150) NOT NULL,
    is_tenant_admin BOOLEAN      NOT NULL DEFAULT FALSE,
    email_verified  BOOLEAN      NOT NULL DEFAULT FALSE,
    status          SMALLINT     NOT NULL DEFAULT 1,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by      UUID         NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by      UUID,
    deleted_at      TIMESTAMPTZ,
    row_version     BIGINT       NOT NULL DEFAULT 1,
    remarks         TEXT,
    CONSTRAINT pk_tenant_users PRIMARY KEY (tenant_user_id),
    CONSTRAINT ck_tenant_users_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_tenant_users_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_tenant_users_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_tenant_users_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_tenant_users_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    -- Required as the parent side of tenant-composite foreign keys such as
    -- iam_user_role_assignments (tenant_id, tenant_user_id).
    CONSTRAINT uq_tenant_users_tenant_user UNIQUE (tenant_id, tenant_user_id)
);

CREATE UNIQUE INDEX uq_tenant_users_tenant_email
    ON polar_tenant.tenant_users (tenant_id, lower(email))
    WHERE is_deleted = FALSE;

CREATE INDEX idx_tenant_users_tenant_id
    ON polar_tenant.tenant_users (tenant_id);

CREATE TABLE polar_tenant.tenant_status_history (
    status_change_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID        NOT NULL,
    from_status      SMALLINT,
    to_status        SMALLINT    NOT NULL,
    changed_reason   TEXT,
    changed_by       UUID,
    -- Append-only exception: this table intentionally has no updated_by,
    -- updated_at, deleted_by, deleted_at, is_deleted, or is_active columns.
    created_by       UUID        NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version      BIGINT      NOT NULL DEFAULT 1,
    remarks          TEXT,
    CONSTRAINT pk_tenant_status_history PRIMARY KEY (status_change_id),
    CONSTRAINT ck_tenant_status_history_from_status CHECK (from_status IS NULL OR from_status IN (0, 1, 2)),
    CONSTRAINT ck_tenant_status_history_to_status CHECK (to_status IN (0, 1, 2)),
    CONSTRAINT ck_tenant_status_history_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_tenant_status_history_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

CREATE INDEX idx_tenant_status_history_tenant_id
    ON polar_tenant.tenant_status_history (tenant_id, created_at);

-- Tenant status history is append-only. Updates and deletes are rejected at
-- the database layer, in addition to the service layer never issuing them.
CREATE OR REPLACE FUNCTION polar_tenant.fn_tenant_status_history_append_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'tenant_status_history is append-only';
END;
$$;

CREATE TRIGGER trg_tenant_status_history_append_only
    BEFORE UPDATE OR DELETE ON polar_tenant.tenant_status_history
    FOR EACH ROW
    EXECUTE FUNCTION polar_tenant.fn_tenant_status_history_append_only();
