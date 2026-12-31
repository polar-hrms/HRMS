-- V75__tenant_notification_overrides.sql
-- Phase 15: copy-on-write tenant overrides for platform notification templates.
--
-- The platform row remains the canonical default. A tenant override points at
-- the platform row through sys_template_id and stores only the changed copy.
-- The legacy text columns on org_branches/org_work_locations are intentionally
-- left in place for one more release cycle.

CREATE TABLE polar_sys.tenant_notification_templates (
    template_id      UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    sys_template_id  UUID         NOT NULL,
    subject_template VARCHAR(255),
    body_template    TEXT,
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
    CONSTRAINT pk_tenant_notification_templates PRIMARY KEY (template_id),
    CONSTRAINT fk_tenant_notification_templates_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_tenant_notification_templates_sys FOREIGN KEY (sys_template_id)
        REFERENCES polar_sys.sys_notification_templates (template_id),
    CONSTRAINT ck_tenant_notification_templates_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_tenant_notification_templates_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_tenant_notification_templates_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_tenant_notification_templates_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_tenant_notification_templates_body CHECK (
        body_template IS NULL OR char_length(trim(body_template)) > 0
    )
);

CREATE UNIQUE INDEX uq_tenant_notification_templates_tenant_sys
    ON polar_sys.tenant_notification_templates (tenant_id, sys_template_id)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_tenant_notification_templates_tenant
    ON polar_sys.tenant_notification_templates (tenant_id);

ALTER TABLE polar_sys.tenant_notification_templates ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_sys.tenant_notification_templates FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_notification_templates_tenant_policy
    ON polar_sys.tenant_notification_templates
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_sys.tenant_notification_templates TO polar_runtime;

-- Tenant notification administration permissions. Only TENANT_ADMIN is
-- granted by default; HR admins do not own workspace-level message copy.
WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000277'::UUID,
         'TENANT_NOTIFICATION_READ', 'View tenant notification template overrides'),
        ('00000000-0000-0000-0000-000000000278'::UUID,
         'TENANT_NOTIFICATION_WRITE', 'Create, update and reset tenant notification template overrides')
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
  AND r.code = 'TENANT_ADMIN'
  AND p.code IN ('TENANT_NOTIFICATION_READ', 'TENANT_NOTIFICATION_WRITE')
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
