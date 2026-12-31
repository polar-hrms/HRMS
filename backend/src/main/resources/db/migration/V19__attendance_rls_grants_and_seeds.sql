-- V19__attendance_rls_grants_and_seeds.sql
-- Phase 6 runtime grants, row-level security, default policies, and the
-- attendance permission catalog.
--
-- The runtime role remains NOBYPASSRLS. These grants allow DML only; the RLS
-- policies below still decide which tenant rows are visible.

GRANT USAGE ON SCHEMA polar_att TO polar_runtime;

GRANT SELECT, INSERT, UPDATE, DELETE
    ON ALL TABLES IN SCHEMA polar_att
    TO polar_runtime;

GRANT USAGE
    ON ALL SEQUENCES IN SCHEMA polar_att
    TO polar_runtime;

GRANT EXECUTE
    ON FUNCTION polar_att.fn_att_attendance_history_append_only()
    TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_att
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_att
    GRANT USAGE ON SEQUENCES TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------
-- The policy is identical to every other tenant-owned module:
--   tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
-- With no tenant setting the right-hand side is NULL and no rows match.
-- FORCE applies the policy even to the table owner.

ALTER TABLE polar_att.att_policies ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_policies FORCE ROW LEVEL SECURITY;
CREATE POLICY att_policies_tenant_policy ON polar_att.att_policies
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_att.att_holidays ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_holidays FORCE ROW LEVEL SECURITY;
CREATE POLICY att_holidays_tenant_policy ON polar_att.att_holidays
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_att.att_records ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_records FORCE ROW LEVEL SECURITY;
CREATE POLICY att_records_tenant_policy ON polar_att.att_records
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_att.att_attendance_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_attendance_history FORCE ROW LEVEL SECURITY;
CREATE POLICY att_attendance_history_tenant_policy ON polar_att.att_attendance_history
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_att.att_regularization_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_regularization_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY att_regularization_requests_tenant_policy
    ON polar_att.att_regularization_requests
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_att.att_period_locks ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_period_locks FORCE ROW LEVEL SECURITY;
CREATE POLICY att_period_locks_tenant_policy ON polar_att.att_period_locks
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

-- ---------------------------------------------------------------------------
-- Default attendance policy backfill
-- ---------------------------------------------------------------------------
-- Every pre-existing tenant receives the same default policy that new tenant
-- registration creates inside its provisioning transaction. The migration role
-- owns the table and FORCE RLS applies to owners too, so the tenant setting is
-- switched per tenant while the backfill runs. The insert is idempotent.

DO $$
DECLARE
    tenant_row RECORD;
BEGIN
    FOR tenant_row IN
        SELECT t.tenant_id
        FROM polar_tenant.tenant_tenants t
        WHERE t.is_deleted = FALSE
        ORDER BY t.tenant_id
    LOOP
        PERFORM set_config('app.tenant_id', tenant_row.tenant_id::text, true);

        INSERT INTO polar_att.att_policies
            (tenant_id, policy_name, created_by, updated_by)
        VALUES
            (tenant_row.tenant_id,
             'Default Attendance Policy',
             '00000000-0000-0000-0000-000000000000',
             '00000000-0000-0000-0000-000000000000')
        ON CONFLICT (tenant_id) DO NOTHING;
    END LOOP;

    PERFORM set_config('app.tenant_id', '', true);
END $$;

-- ---------------------------------------------------------------------------
-- Phase 6 permission catalog
-- ---------------------------------------------------------------------------
-- The Phase 2 catalog contains legacy ATTENDANCE_MANAGE,
-- TEAM_ATTENDANCE_VIEW, and OWN_ATTENDANCE_VIEW codes. They are left
-- untouched; Phase 6 authorization uses the explicit codes below so
-- self-service, tenant-wide, team, configuration, workflow, and review access
-- can be granted independently.

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000245'::UUID, 'ATTENDANCE_SELF_READ', 'View own attendance records and monthly summary'),
        ('00000000-0000-0000-0000-000000000246'::UUID, 'ATTENDANCE_CHECK_IN', 'Check in to own attendance'),
        ('00000000-0000-0000-0000-000000000247'::UUID, 'ATTENDANCE_CHECK_OUT', 'Check out from own attendance'),
        ('00000000-0000-0000-0000-000000000248'::UUID, 'ATTENDANCE_READ', 'View any employee attendance record in the tenant'),
        ('00000000-0000-0000-0000-000000000249'::UUID, 'ATTENDANCE_TEAM_READ', 'View attendance records for direct and indirect reports'),
        ('00000000-0000-0000-0000-000000000250'::UUID, 'ATTENDANCE_WRITE', 'Create and correct employee attendance records'),
        ('00000000-0000-0000-0000-000000000251'::UUID, 'ATTENDANCE_REGULARIZATION_SELF_CREATE', 'Submit own attendance regularization requests'),
        ('00000000-0000-0000-0000-000000000252'::UUID, 'ATTENDANCE_REGULARIZATION_READ', 'View attendance regularization requests'),
        ('00000000-0000-0000-0000-000000000253'::UUID, 'ATTENDANCE_REGULARIZATION_REVIEW', 'Approve or reject attendance regularization requests'),
        ('00000000-0000-0000-0000-000000000254'::UUID, 'ATTENDANCE_POLICY_READ', 'View the attendance policy and holiday calendar'),
        ('00000000-0000-0000-0000-000000000255'::UUID, 'ATTENDANCE_POLICY_WRITE', 'Update the attendance policy'),
        ('00000000-0000-0000-0000-000000000256'::UUID, 'ATTENDANCE_HOLIDAY_WRITE', 'Create, update and delete holidays'),
        ('00000000-0000-0000-0000-000000000257'::UUID, 'ATTENDANCE_PERIOD_LOCK_WRITE', 'Lock and reopen attendance periods')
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

-- TENANT_ADMIN and HR_ADMIN receive every attendance permission.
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
      'ATTENDANCE_SELF_READ',
      'ATTENDANCE_CHECK_IN',
      'ATTENDANCE_CHECK_OUT',
      'ATTENDANCE_READ',
      'ATTENDANCE_TEAM_READ',
      'ATTENDANCE_WRITE',
      'ATTENDANCE_REGULARIZATION_SELF_CREATE',
      'ATTENDANCE_REGULARIZATION_READ',
      'ATTENDANCE_REGULARIZATION_REVIEW',
      'ATTENDANCE_POLICY_READ',
      'ATTENDANCE_POLICY_WRITE',
      'ATTENDANCE_HOLIDAY_WRITE',
      'ATTENDANCE_PERIOD_LOCK_WRITE'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- MANAGER can use self-service, view team attendance, review team
-- regularization requests, and read the policy. Managers cannot configure
-- attendance or correct records directly.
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
      'ATTENDANCE_SELF_READ',
      'ATTENDANCE_CHECK_IN',
      'ATTENDANCE_CHECK_OUT',
      'ATTENDANCE_TEAM_READ',
      'ATTENDANCE_REGULARIZATION_SELF_CREATE',
      'ATTENDANCE_REGULARIZATION_READ',
      'ATTENDANCE_REGULARIZATION_REVIEW',
      'ATTENDANCE_POLICY_READ'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- EMPLOYEE can read, check in/out, and submit own regularization requests.
INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
CROSS JOIN polar_iam.iam_permissions p
WHERE r.tenant_id IS NULL
  AND r.code = 'EMPLOYEE'
  AND p.code IN (
      'ATTENDANCE_SELF_READ',
      'ATTENDANCE_CHECK_IN',
      'ATTENDANCE_CHECK_OUT',
      'ATTENDANCE_REGULARIZATION_SELF_CREATE'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
