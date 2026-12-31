-- V12__org_emp_grants_and_seeds.sql
-- Phase 4 grants, organization profile backfill, and permission catalog.
--
-- The runtime role remains NOBYPASSRLS. The grants below only allow DML; the
-- RLS policies from V11 still decide which tenant rows are visible.

GRANT USAGE ON SCHEMA polar_org, polar_emp TO polar_runtime;

GRANT SELECT, INSERT, UPDATE, DELETE
    ON ALL TABLES IN SCHEMA polar_org, polar_emp
    TO polar_runtime;

GRANT USAGE
    ON ALL SEQUENCES IN SCHEMA polar_org, polar_emp
    TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_org
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA polar_emp
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_org
    GRANT USAGE ON SEQUENCES TO polar_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA polar_emp
    GRANT USAGE ON SEQUENCES TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Organization profile backfill
-- ---------------------------------------------------------------------------
-- Every pre-existing tenant receives a usable profile. The migration role owns
-- the table and FORCE RLS applies to owners too, so the tenant setting is
-- switched per tenant while the backfill runs. The insert is idempotent.

DO $$
DECLARE
    tenant_row RECORD;
BEGIN
    FOR tenant_row IN
        SELECT t.tenant_id, t.legal_name
        FROM polar_tenant.tenant_tenants t
        WHERE t.is_deleted = FALSE
        ORDER BY t.tenant_id
    LOOP
        PERFORM set_config('app.tenant_id', tenant_row.tenant_id::text, true);

        INSERT INTO polar_org.org_organization_profiles
            (tenant_id, legal_name, created_by, updated_by)
        VALUES
            (tenant_row.tenant_id,
             tenant_row.legal_name,
             '00000000-0000-0000-0000-000000000000',
             '00000000-0000-0000-0000-000000000000')
        ON CONFLICT (tenant_id) DO NOTHING;
    END LOOP;

    PERFORM set_config('app.tenant_id', '', true);
END $$;

-- ---------------------------------------------------------------------------
-- Phase 4 permission catalog
-- ---------------------------------------------------------------------------
-- Roles remain grouping only; permission codes are the authoritative
-- authorization signal used by @PreAuthorize.

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000223'::UUID, 'ORG_DEPARTMENT_READ', 'View departments'),
        ('00000000-0000-0000-0000-000000000224'::UUID, 'ORG_DEPARTMENT_WRITE', 'Create, update and delete departments'),
        ('00000000-0000-0000-0000-000000000225'::UUID, 'ORG_DESIGNATION_READ', 'View designations'),
        ('00000000-0000-0000-0000-000000000226'::UUID, 'ORG_DESIGNATION_WRITE', 'Create, update and delete designations'),
        ('00000000-0000-0000-0000-000000000227'::UUID, 'ORG_BRANCH_READ', 'View branches'),
        ('00000000-0000-0000-0000-000000000228'::UUID, 'ORG_BRANCH_WRITE', 'Create, update and delete branches'),
        ('00000000-0000-0000-0000-000000000229'::UUID, 'ORG_WORK_LOCATION_READ', 'View work locations'),
        ('00000000-0000-0000-0000-000000000230'::UUID, 'ORG_WORK_LOCATION_WRITE', 'Create, update and delete work locations'),
        ('00000000-0000-0000-0000-000000000231'::UUID, 'ORG_EMPLOYMENT_TYPE_READ', 'View employment types'),
        ('00000000-0000-0000-0000-000000000232'::UUID, 'ORG_EMPLOYMENT_TYPE_WRITE', 'Create, update and delete employment types'),
        ('00000000-0000-0000-0000-000000000233'::UUID, 'ORG_PROFILE_READ', 'View the organization profile'),
        ('00000000-0000-0000-0000-000000000234'::UUID, 'ORG_PROFILE_WRITE', 'Update the organization profile'),
        ('00000000-0000-0000-0000-000000000235'::UUID, 'EMPLOYEE_READ', 'View all employees in the tenant'),
        ('00000000-0000-0000-0000-000000000236'::UUID, 'EMPLOYEE_WRITE', 'Create, update and delete employees'),
        ('00000000-0000-0000-0000-000000000237'::UUID, 'EMPLOYEE_READ_SELF', 'View own employee profile'),
        ('00000000-0000-0000-0000-000000000238'::UUID, 'EMPLOYEE_READ_TEAM', 'View direct and indirect reports'),
        ('00000000-0000-0000-0000-000000000239'::UUID, 'EMPLOYEE_STATUS_WRITE', 'Change employee employment status')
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

-- TENANT_ADMIN and HR_ADMIN receive every ORG_* permission plus the full
-- employee administration set.
INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
CROSS JOIN polar_iam.iam_permissions p
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
  AND (
      p.code LIKE 'ORG\_%' ESCAPE '\'
      OR p.code IN (
          'EMPLOYEE_READ',
          'EMPLOYEE_WRITE',
          'EMPLOYEE_READ_SELF',
          'EMPLOYEE_READ_TEAM',
          'EMPLOYEE_STATUS_WRITE'
      )
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- MANAGER receives read-only organization access plus team and self views.
INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
CROSS JOIN polar_iam.iam_permissions p
WHERE r.tenant_id IS NULL
  AND r.code = 'MANAGER'
  AND (
      p.code LIKE 'ORG\_%\_READ' ESCAPE '\'
      OR p.code IN ('EMPLOYEE_READ_TEAM', 'EMPLOYEE_READ_SELF')
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- EMPLOYEE receives only the self-view permission.
INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p ON p.code = 'EMPLOYEE_READ_SELF'
WHERE r.tenant_id IS NULL
  AND r.code = 'EMPLOYEE'
  AND p.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
