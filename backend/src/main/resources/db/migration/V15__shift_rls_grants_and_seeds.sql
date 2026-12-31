-- V15__shift_rls_grants_and_seeds.sql
-- Phase 5 runtime grants, row-level security, and permission catalog.
--
-- The runtime role remains NOBYPASSRLS. These grants allow DML only; the RLS
-- policies below still decide which tenant rows are visible.

GRANT USAGE ON SCHEMA polar_shift TO polar_runtime;

GRANT SELECT, INSERT, UPDATE, DELETE
    ON ALL TABLES IN SCHEMA polar_shift
    TO polar_runtime;

GRANT USAGE
    ON ALL SEQUENCES IN SCHEMA polar_shift
    TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_shift
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_shift
    GRANT USAGE ON SEQUENCES TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------
-- The policy is identical to every other tenant-owned module:
--   tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
-- With no tenant setting the right-hand side is NULL and no rows match.
-- FORCE applies the policy even to the table owner.

ALTER TABLE polar_shift.shift_shifts ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_shift.shift_shifts FORCE ROW LEVEL SECURITY;
CREATE POLICY shift_shifts_tenant_policy ON polar_shift.shift_shifts
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_shift.shift_working_days ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_shift.shift_working_days FORCE ROW LEVEL SECURITY;
CREATE POLICY shift_working_days_tenant_policy ON polar_shift.shift_working_days
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_shift.shift_assignments ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_shift.shift_assignments FORCE ROW LEVEL SECURITY;
CREATE POLICY shift_assignments_tenant_policy ON polar_shift.shift_assignments
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

-- ---------------------------------------------------------------------------
-- Phase 5 permission catalog
-- ---------------------------------------------------------------------------
-- The Phase 2 catalog contains legacy SHIFT_MANAGE and OWN_SHIFT_VIEW codes.
-- They are left untouched; Phase 5 authorization uses the explicit codes below
-- so read, write, assignment, and self-service access can be granted
-- independently.

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000240'::UUID, 'SHIFT_READ', 'View shift master data'),
        ('00000000-0000-0000-0000-000000000241'::UUID, 'SHIFT_WRITE', 'Create, update and delete shifts'),
        ('00000000-0000-0000-0000-000000000242'::UUID, 'SHIFT_ASSIGNMENT_READ', 'View any employee shift assignment in the tenant'),
        ('00000000-0000-0000-0000-000000000243'::UUID, 'SHIFT_ASSIGNMENT_WRITE', 'Assign and end employee shifts'),
        ('00000000-0000-0000-0000-000000000244'::UUID, 'SHIFT_SELF_READ', 'View own current and historical shift assignments')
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

-- TENANT_ADMIN and HR_ADMIN receive every shift permission.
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
      'SHIFT_READ',
      'SHIFT_WRITE',
      'SHIFT_ASSIGNMENT_READ',
      'SHIFT_ASSIGNMENT_WRITE',
      'SHIFT_SELF_READ'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- MANAGER can read shift master data and view their own shift, but cannot
-- mutate shift master data or see tenant-wide assignment records.
INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
CROSS JOIN polar_iam.iam_permissions p
WHERE r.tenant_id IS NULL
  AND r.code = 'MANAGER'
  AND p.code IN ('SHIFT_READ', 'SHIFT_SELF_READ')
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- EMPLOYEE can view only their own shift.
INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p ON p.code = 'SHIFT_SELF_READ'
WHERE r.tenant_id IS NULL
  AND r.code = 'EMPLOYEE'
  AND p.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
