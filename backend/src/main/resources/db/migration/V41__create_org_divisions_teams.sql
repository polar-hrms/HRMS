-- V41__create_org_divisions_teams.sql
-- Phase 12 organization depth, part 1: divisions, teams and team membership.
--
-- Every table is tenant-owned and receives the standard common columns from
-- DATABASE_DESIGN.md section 5. Composite foreign keys keep references inside
-- the tenant boundary. RLS is enabled and forced exactly like Phase 4.

CREATE TABLE polar_org.org_divisions (
    division_id      UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    division_code    VARCHAR(40)  NOT NULL,
    division_name    VARCHAR(150) NOT NULL,
    head_employee_id UUID,
    description      TEXT,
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
    CONSTRAINT pk_org_divisions PRIMARY KEY (division_id),
    CONSTRAINT ck_org_divisions_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_divisions_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_divisions_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_divisions_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_org_divisions_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_divisions_tenant_division UNIQUE (tenant_id, division_id),
    CONSTRAINT fk_org_divisions_head FOREIGN KEY (tenant_id, head_employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE UNIQUE INDEX uq_org_divisions_tenant_code
    ON polar_org.org_divisions (tenant_id, division_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_divisions_tenant_id
    ON polar_org.org_divisions (tenant_id);

CREATE TABLE polar_org.org_teams (
    team_id          UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    team_code        VARCHAR(40)  NOT NULL,
    team_name        VARCHAR(150) NOT NULL,
    parent_team_id   UUID,
    division_id      UUID,
    department_id    UUID,
    lead_employee_id UUID,
    description      TEXT,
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
    CONSTRAINT pk_org_teams PRIMARY KEY (team_id),
    CONSTRAINT ck_org_teams_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_teams_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_teams_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_teams_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_teams_not_self_parent CHECK (parent_team_id <> team_id),
    CONSTRAINT fk_org_teams_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_teams_tenant_team UNIQUE (tenant_id, team_id),
    CONSTRAINT fk_org_teams_parent FOREIGN KEY (tenant_id, parent_team_id)
        REFERENCES polar_org.org_teams (tenant_id, team_id),
    CONSTRAINT fk_org_teams_division FOREIGN KEY (tenant_id, division_id)
        REFERENCES polar_org.org_divisions (tenant_id, division_id),
    CONSTRAINT fk_org_teams_department FOREIGN KEY (tenant_id, department_id)
        REFERENCES polar_org.org_departments (tenant_id, department_id),
    CONSTRAINT fk_org_teams_lead FOREIGN KEY (tenant_id, lead_employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE UNIQUE INDEX uq_org_teams_tenant_code
    ON polar_org.org_teams (tenant_id, team_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_teams_tenant_id
    ON polar_org.org_teams (tenant_id);

CREATE INDEX ix_org_teams_tenant_parent
    ON polar_org.org_teams (tenant_id, parent_team_id);

CREATE TABLE polar_org.org_team_members (
    team_member_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL,
    team_id        UUID         NOT NULL,
    employee_id    UUID         NOT NULL,
    role           VARCHAR(20)  NOT NULL DEFAULT 'MEMBER',
    effective_from DATE         NOT NULL DEFAULT CURRENT_DATE,
    effective_to   DATE,
    status         SMALLINT     NOT NULL DEFAULT 1,
    is_active      BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by     UUID         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by     UUID         NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by     UUID,
    deleted_at     TIMESTAMPTZ,
    row_version    BIGINT       NOT NULL DEFAULT 1,
    remarks        TEXT,
    CONSTRAINT pk_org_team_members PRIMARY KEY (team_member_id),
    CONSTRAINT ck_org_team_members_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_team_members_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_team_members_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_team_members_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_team_members_role CHECK (role IN ('LEAD', 'MEMBER')),
    CONSTRAINT ck_org_team_members_dates CHECK (
        effective_to IS NULL OR effective_to >= effective_from
    ),
    CONSTRAINT fk_org_team_members_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_org_team_members_team FOREIGN KEY (tenant_id, team_id)
        REFERENCES polar_org.org_teams (tenant_id, team_id),
    CONSTRAINT fk_org_team_members_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

-- One open membership row per employee and team; closed rows keep history.
CREATE UNIQUE INDEX uq_org_team_members_tenant_team_employee_open
    ON polar_org.org_team_members (tenant_id, team_id, employee_id)
    WHERE is_deleted = FALSE AND effective_to IS NULL;

CREATE INDEX ix_org_team_members_tenant_team
    ON polar_org.org_team_members (tenant_id, team_id);

CREATE INDEX ix_org_team_members_tenant_employee
    ON polar_org.org_team_members (tenant_id, employee_id);

-- ---------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------

ALTER TABLE polar_org.org_divisions ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_divisions FORCE ROW LEVEL SECURITY;
CREATE POLICY org_divisions_tenant_policy ON polar_org.org_divisions
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_teams ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_teams FORCE ROW LEVEL SECURITY;
CREATE POLICY org_teams_tenant_policy ON polar_org.org_teams
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_team_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_team_members FORCE ROW LEVEL SECURITY;
CREATE POLICY org_team_members_tenant_policy ON polar_org.org_team_members
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_org.org_divisions, polar_org.org_teams, polar_org.org_team_members
    TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Phase 12 permission catalog and role grants
-- ---------------------------------------------------------------------------

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000300'::UUID, 'ORG_DIVISION_READ', 'View divisions'),
        ('00000000-0000-0000-0000-000000000301'::UUID, 'ORG_DIVISION_WRITE', 'Create, update and delete divisions'),
        ('00000000-0000-0000-0000-000000000302'::UUID, 'ORG_TEAM_READ', 'View teams and team membership'),
        ('00000000-0000-0000-0000-000000000303'::UUID, 'ORG_TEAM_WRITE', 'Create, update and delete teams and membership'),
        ('00000000-0000-0000-0000-000000000304'::UUID, 'ORG_JOB_GRADE_READ', 'View job grades'),
        ('00000000-0000-0000-0000-000000000305'::UUID, 'ORG_JOB_GRADE_WRITE', 'Create, update and delete job grades'),
        ('00000000-0000-0000-0000-000000000306'::UUID, 'ORG_COST_CENTER_READ', 'View cost centers'),
        ('00000000-0000-0000-0000-000000000307'::UUID, 'ORG_COST_CENTER_WRITE', 'Create, update and delete cost centers'),
        ('00000000-0000-0000-0000-000000000308'::UUID, 'ORG_POSITION_READ', 'View positions'),
        ('00000000-0000-0000-0000-000000000309'::UUID, 'ORG_POSITION_WRITE', 'Create, update and delete positions'),
        ('00000000-0000-0000-0000-000000000310'::UUID, 'ORG_CHART_READ', 'View the organization chart'),
        ('00000000-0000-0000-0000-000000000311'::UUID, 'EMPLOYEE_FAMILY_READ', 'View employee family and nominee details'),
        ('00000000-0000-0000-0000-000000000312'::UUID, 'EMPLOYEE_BANK_READ', 'View and decrypt employee bank account details'),
        ('00000000-0000-0000-0000-000000000313'::UUID, 'EMPLOYEE_STATUTORY_READ', 'View and decrypt employee statutory identifiers'),
        ('00000000-0000-0000-0000-000000000314'::UUID, 'EMPLOYEE_LIFECYCLE_READ', 'View employee lifecycle events')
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

-- Tenant administrators and HR administrators receive the full Phase 12 set.
INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
CROSS JOIN polar_iam.iam_permissions p
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
  AND p.code IN (
      'ORG_DIVISION_READ', 'ORG_DIVISION_WRITE',
      'ORG_TEAM_READ', 'ORG_TEAM_WRITE',
      'ORG_JOB_GRADE_READ', 'ORG_JOB_GRADE_WRITE',
      'ORG_COST_CENTER_READ', 'ORG_COST_CENTER_WRITE',
      'ORG_POSITION_READ', 'ORG_POSITION_WRITE',
      'ORG_CHART_READ',
      'EMPLOYEE_FAMILY_READ', 'EMPLOYEE_BANK_READ',
      'EMPLOYEE_STATUTORY_READ', 'EMPLOYEE_LIFECYCLE_READ'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- Managers read the structure and the chart, never encrypted identifiers.
INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
CROSS JOIN polar_iam.iam_permissions p
WHERE r.tenant_id IS NULL
  AND r.code = 'MANAGER'
  AND p.code IN (
      'ORG_DIVISION_READ', 'ORG_TEAM_READ', 'ORG_JOB_GRADE_READ',
      'ORG_COST_CENTER_READ', 'ORG_POSITION_READ', 'ORG_CHART_READ'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
