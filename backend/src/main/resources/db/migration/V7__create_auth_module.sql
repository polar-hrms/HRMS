-- V7__create_auth_module.sql
-- Phase 3 authentication tables.
--
-- polar_auth is created in V1 and must not be recreated here.
--
-- Tenant-owned tables (RLS ENABLE + FORCE):
--   polar_auth.auth_refresh_tokens
--   polar_auth.auth_email_verifications
--   polar_auth.auth_password_resets
--
-- Deliberately not tenant-scoped:
--   polar_auth.auth_login_attempts
--     Login is pre-authentication and rate limiting is keyed by normalized
--     email. There is no tenant identity available before credentials are
--     verified. IP addresses are recorded for audit. Access is restricted to
--     the login flow; the table carries no passwords or tokens.

CREATE TABLE polar_auth.auth_refresh_tokens (
    refresh_token_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    tenant_user_id   UUID         NOT NULL,
    token_hash       VARCHAR(200) NOT NULL,
    issued_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at       TIMESTAMPTZ  NOT NULL,
    revoked_at       TIMESTAMPTZ,
    replaced_by      UUID,
    user_agent       VARCHAR(500),
    ip_address       VARCHAR(45),
    -- Mandatory common columns. Token rows are append-only and audit-oriented:
    -- revocation is expressed by revoked_at, never by is_deleted. is_deleted is
    -- present for structural consistency and remains FALSE for token rows.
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
    CONSTRAINT pk_auth_refresh_tokens PRIMARY KEY (refresh_token_id),
    CONSTRAINT ck_auth_refresh_tokens_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_auth_refresh_tokens_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_auth_refresh_tokens_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_auth_refresh_tokens_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_auth_refresh_tokens_expiry CHECK (expires_at > issued_at),
    CONSTRAINT fk_auth_refresh_tokens_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_auth_refresh_tokens_user FOREIGN KEY (tenant_id, tenant_user_id)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT fk_auth_refresh_tokens_replaced_by FOREIGN KEY (replaced_by)
        REFERENCES polar_auth.auth_refresh_tokens (refresh_token_id)
);

CREATE INDEX ix_auth_refresh_tokens_tenant_user
    ON polar_auth.auth_refresh_tokens (tenant_id, tenant_user_id);

-- Token hashes are globally unique and are looked up before tenant context
-- exists, so the uniqueness index is intentionally not tenant-scoped.
CREATE UNIQUE INDEX ux_auth_refresh_tokens_hash
    ON polar_auth.auth_refresh_tokens (token_hash);

CREATE INDEX ix_auth_refresh_tokens_expiry
    ON polar_auth.auth_refresh_tokens (expires_at);

CREATE TABLE polar_auth.auth_email_verifications (
    verification_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL,
    tenant_user_id  UUID         NOT NULL,
    token_hash      VARCHAR(200) NOT NULL,
    expires_at      TIMESTAMPTZ  NOT NULL,
    verified_at     TIMESTAMPTZ,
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
    CONSTRAINT pk_auth_email_verifications PRIMARY KEY (verification_id),
    CONSTRAINT ck_auth_email_verifications_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_auth_email_verifications_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_auth_email_verifications_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_auth_email_verifications_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_auth_email_verifications_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_auth_email_verifications_user FOREIGN KEY (tenant_id, tenant_user_id)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id)
);

CREATE UNIQUE INDEX ux_auth_email_verifications_hash
    ON polar_auth.auth_email_verifications (token_hash);

CREATE INDEX ix_auth_email_verifications_tenant_user
    ON polar_auth.auth_email_verifications (tenant_id, tenant_user_id);

CREATE TABLE polar_auth.auth_password_resets (
    password_reset_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id         UUID         NOT NULL,
    tenant_user_id    UUID         NOT NULL,
    token_hash        VARCHAR(200) NOT NULL,
    expires_at        TIMESTAMPTZ  NOT NULL,
    used_at           TIMESTAMPTZ,
    status            SMALLINT     NOT NULL DEFAULT 1,
    is_active         BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by        UUID         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        UUID         NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by        UUID,
    deleted_at        TIMESTAMPTZ,
    row_version       BIGINT       NOT NULL DEFAULT 1,
    remarks           TEXT,
    CONSTRAINT pk_auth_password_resets PRIMARY KEY (password_reset_id),
    CONSTRAINT ck_auth_password_resets_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_auth_password_resets_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_auth_password_resets_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_auth_password_resets_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_auth_password_resets_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_auth_password_resets_user FOREIGN KEY (tenant_id, tenant_user_id)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id)
);

CREATE UNIQUE INDEX ux_auth_password_resets_hash
    ON polar_auth.auth_password_resets (token_hash);

CREATE INDEX ix_auth_password_resets_tenant_user
    ON polar_auth.auth_password_resets (tenant_id, tenant_user_id);

-- Audit-style exception: login attempts are pre-authentication records and
-- intentionally carry no tenant_id or common audit columns. They are written
-- and read only by AuthLoginAttemptService.
CREATE TABLE polar_auth.auth_login_attempts (
    login_attempt_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    email            VARCHAR(255) NOT NULL,
    ip_address       VARCHAR(45)  NOT NULL,
    attempted_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    success          BOOLEAN      NOT NULL,
    failure_reason   VARCHAR(100),
    CONSTRAINT pk_auth_login_attempts PRIMARY KEY (login_attempt_id)
);

CREATE INDEX ix_auth_login_attempts_email_time
    ON polar_auth.auth_login_attempts (email, attempted_at DESC);

-- ---------------------------------------------------------------------------
-- Row-Level Security
-- ---------------------------------------------------------------------------

ALTER TABLE polar_auth.auth_refresh_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_auth.auth_refresh_tokens FORCE ROW LEVEL SECURITY;
CREATE POLICY auth_refresh_tokens_tenant_policy ON polar_auth.auth_refresh_tokens
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_auth.auth_email_verifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_auth.auth_email_verifications FORCE ROW LEVEL SECURITY;
CREATE POLICY auth_email_verifications_tenant_policy ON polar_auth.auth_email_verifications
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_auth.auth_password_resets ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_auth.auth_password_resets FORCE ROW LEVEL SECURITY;
CREATE POLICY auth_password_resets_tenant_policy ON polar_auth.auth_password_resets
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

-- auth_login_attempts is intentionally NOT RLS-protected (documented above).

-- ---------------------------------------------------------------------------
-- Narrow pre-authentication lookup functions
-- ---------------------------------------------------------------------------
-- Login, refresh, email verification, and password reset arrive without a
-- tenant context. RLS on the tenant-owned auth tables would otherwise make the
-- lookup impossible. These SECURITY DEFINER functions are owned by a dedicated
-- NOLOGIN role with BYPASSRLS and expose only exact-match lookups by email or
-- token hash. polar_runtime is NOT a member of that role and can only EXECUTE
-- the functions.

CREATE ROLE polar_auth_lookup
    NOLOGIN
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    BYPASSRLS;

GRANT polar_auth_lookup TO CURRENT_USER;

GRANT USAGE ON SCHEMA polar_tenant, polar_auth TO polar_auth_lookup;
GRANT SELECT ON polar_tenant.tenant_users, polar_tenant.tenant_tenants
    TO polar_auth_lookup;
GRANT SELECT ON
    polar_auth.auth_refresh_tokens,
    polar_auth.auth_email_verifications,
    polar_auth.auth_password_resets
    TO polar_auth_lookup;

CREATE FUNCTION polar_auth.fn_lookup_login_user(p_email TEXT)
RETURNS TABLE (
    tenant_id        UUID,
    tenant_user_id   UUID,
    email            VARCHAR,
    password_hash    VARCHAR,
    display_name     VARCHAR,
    email_verified   BOOLEAN,
    user_status      SMALLINT,
    user_is_active   BOOLEAN,
    user_is_deleted  BOOLEAN,
    tenant_status    SMALLINT,
    tenant_is_active BOOLEAN,
    tenant_is_deleted BOOLEAN
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, polar_tenant
AS $$
    SELECT tu.tenant_id,
           tu.tenant_user_id,
           tu.email,
           tu.password_hash,
           tu.display_name,
           tu.email_verified,
           tu.status,
           tu.is_active,
           tu.is_deleted,
           t.status,
           t.is_active,
           t.is_deleted
    FROM polar_tenant.tenant_users tu
    JOIN polar_tenant.tenant_tenants t ON t.tenant_id = tu.tenant_id
    WHERE lower(tu.email) = lower(p_email)
      AND tu.is_deleted = FALSE
    ORDER BY tu.created_at ASC, tu.tenant_user_id ASC
    LIMIT 1;
$$;

ALTER FUNCTION polar_auth.fn_lookup_login_user(TEXT) OWNER TO polar_auth_lookup;

CREATE FUNCTION polar_auth.fn_lookup_refresh_token(p_token_hash TEXT)
RETURNS TABLE (
    refresh_token_id UUID,
    tenant_id        UUID,
    tenant_user_id   UUID,
    expires_at       TIMESTAMPTZ,
    revoked_at       TIMESTAMPTZ,
    replaced_by      UUID
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, polar_auth
AS $$
    SELECT rt.refresh_token_id,
           rt.tenant_id,
           rt.tenant_user_id,
           rt.expires_at,
           rt.revoked_at,
           rt.replaced_by
    FROM polar_auth.auth_refresh_tokens rt
    WHERE rt.token_hash = p_token_hash
    LIMIT 1;
$$;

ALTER FUNCTION polar_auth.fn_lookup_refresh_token(TEXT) OWNER TO polar_auth_lookup;

CREATE FUNCTION polar_auth.fn_lookup_email_verification(p_token_hash TEXT)
RETURNS TABLE (
    verification_id UUID,
    tenant_id       UUID,
    tenant_user_id  UUID,
    expires_at      TIMESTAMPTZ,
    verified_at     TIMESTAMPTZ
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, polar_auth
AS $$
    SELECT ev.verification_id,
           ev.tenant_id,
           ev.tenant_user_id,
           ev.expires_at,
           ev.verified_at
    FROM polar_auth.auth_email_verifications ev
    WHERE ev.token_hash = p_token_hash
    LIMIT 1;
$$;

ALTER FUNCTION polar_auth.fn_lookup_email_verification(TEXT) OWNER TO polar_auth_lookup;

CREATE FUNCTION polar_auth.fn_lookup_password_reset(p_token_hash TEXT)
RETURNS TABLE (
    password_reset_id UUID,
    tenant_id         UUID,
    tenant_user_id    UUID,
    expires_at        TIMESTAMPTZ,
    used_at           TIMESTAMPTZ
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, polar_auth
AS $$
    SELECT pr.password_reset_id,
           pr.tenant_id,
           pr.tenant_user_id,
           pr.expires_at,
           pr.used_at
    FROM polar_auth.auth_password_resets pr
    WHERE pr.token_hash = p_token_hash
    LIMIT 1;
$$;

ALTER FUNCTION polar_auth.fn_lookup_password_reset(TEXT) OWNER TO polar_auth_lookup;

-- ---------------------------------------------------------------------------
-- Auth-scoped permission catalog
-- ---------------------------------------------------------------------------
-- All four tenant roles may use the self-service authentication endpoints.
-- PLATFORM_ADMIN deliberately receives none of these; platform administrators
-- do not use the tenant login flow.

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000218'::UUID, 'AUTH_LOGIN', 'Log in to a tenant account'),
        ('00000000-0000-0000-0000-000000000219'::UUID, 'AUTH_LOGOUT', 'Log out of a tenant account'),
        ('00000000-0000-0000-0000-000000000220'::UUID, 'AUTH_REFRESH', 'Refresh an access token'),
        ('00000000-0000-0000-0000-000000000221'::UUID, 'AUTH_VERIFY_EMAIL', 'Verify an account email address'),
        ('00000000-0000-0000-0000-000000000222'::UUID, 'AUTH_RESET_PASSWORD', 'Reset an account password')
)
INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
SELECT np.permission_id, np.code, np.description,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM new_permissions np
WHERE NOT EXISTS (
    SELECT 1 FROM polar_iam.iam_permissions p
    WHERE p.code = np.code AND p.is_deleted = FALSE
);

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
CROSS JOIN polar_iam.iam_permissions p
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN', 'MANAGER', 'EMPLOYEE')
  AND p.code IN ('AUTH_LOGIN', 'AUTH_LOGOUT', 'AUTH_REFRESH', 'AUTH_VERIFY_EMAIL', 'AUTH_RESET_PASSWORD')
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
