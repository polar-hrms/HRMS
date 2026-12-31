-- V23__leave_rls_grants_and_seeds.sql
-- Phase 7 runtime grants, row-level security, the attendance-history change
-- type extension, and the leave permission catalog.
--
-- The runtime role remains NOBYPASSRLS. These grants allow DML only; the RLS
-- policies below still decide which tenant rows are visible.

GRANT USAGE ON SCHEMA polar_lev TO polar_runtime;

GRANT SELECT, INSERT, UPDATE, DELETE
    ON ALL TABLES IN SCHEMA polar_lev
    TO polar_runtime;

GRANT USAGE
    ON ALL SEQUENCES IN SCHEMA polar_lev
    TO polar_runtime;

GRANT EXECUTE
    ON FUNCTION polar_lev.fn_lev_leave_ledger_append_only()
    TO polar_runtime;

GRANT EXECUTE
    ON FUNCTION polar_lev.fn_lev_leave_approvals_append_only()
    TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_lev
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_lev
    GRANT USAGE ON SEQUENCES TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------
-- The policy is identical to every other tenant-owned module:
--   tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
-- With no tenant setting the right-hand side is NULL and no rows match.
-- FORCE applies the policy even to the table owner.

ALTER TABLE polar_lev.lev_leave_types ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_types FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_types_tenant_policy ON polar_lev.lev_leave_types
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_lev.lev_leave_policies ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_policies FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_policies_tenant_policy ON polar_lev.lev_leave_policies
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_lev.lev_leave_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_requests_tenant_policy ON polar_lev.lev_leave_requests
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_lev.lev_leave_balances ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_balances FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_balances_tenant_policy ON polar_lev.lev_leave_balances
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_lev.lev_leave_ledger ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_ledger FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_ledger_tenant_policy ON polar_lev.lev_leave_ledger
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_lev.lev_leave_approvals ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_approvals FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_approvals_tenant_policy ON polar_lev.lev_leave_approvals
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

-- ---------------------------------------------------------------------------
-- Authorized additive extension of the Phase 6 attendance history domain
-- ---------------------------------------------------------------------------
-- V17 created the change-type check with five values. Phase 7 approval writes
-- LEAVE_APPROVED history rows. LEAVE_CANCELLED is reserved for the Phase 8 HR
-- revoke flow documented as deferred; allowing it now keeps the change-type
-- domain stable without changing any existing row or value.

ALTER TABLE polar_att.att_attendance_history
    DROP CONSTRAINT ck_att_attendance_history_change_type;

ALTER TABLE polar_att.att_attendance_history
    ADD CONSTRAINT ck_att_attendance_history_change_type CHECK (
        change_type IN (
            'CHECK_IN',
            'CHECK_OUT',
            'HR_ENTRY',
            'HR_CORRECTION',
            'REGULARIZATION_APPROVED',
            'LEAVE_APPROVED',
            'LEAVE_CANCELLED'
        )
    );

-- ---------------------------------------------------------------------------
-- Phase 7 permission catalog
-- ---------------------------------------------------------------------------
-- Legacy Phase 2 codes (LEAVE_POLICY_MANAGE, LEAVE_REQUEST_APPLY,
-- OWN_LEAVE_BALANCE_VIEW) remain untouched. Phase 7 authorization uses the
-- explicit codes below. LEAVE_REQUEST_APPROVE already exists from Phase 2 and
-- is reused rather than duplicated.

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000258'::UUID, 'LEAVE_TYPE_READ', 'View leave types'),
        ('00000000-0000-0000-0000-000000000259'::UUID, 'LEAVE_TYPE_WRITE', 'Create, update and delete leave types'),
        ('00000000-0000-0000-0000-000000000260'::UUID, 'LEAVE_POLICY_READ', 'View leave policies'),
        ('00000000-0000-0000-0000-000000000261'::UUID, 'LEAVE_POLICY_WRITE', 'Create, update and delete leave policies'),
        ('00000000-0000-0000-0000-000000000262'::UUID, 'LEAVE_REQUEST_SELF_CREATE', 'Apply for and cancel own leave requests'),
        ('00000000-0000-0000-0000-000000000263'::UUID, 'LEAVE_REQUEST_SELF_READ', 'View own leave requests'),
        ('00000000-0000-0000-0000-000000000264'::UUID, 'LEAVE_REQUEST_READ', 'View all leave requests in the tenant'),
        ('00000000-0000-0000-0000-000000000265'::UUID, 'LEAVE_REQUEST_READ_TEAM', 'View leave requests for direct and indirect reports'),
        ('00000000-0000-0000-0000-000000000266'::UUID, 'LEAVE_BALANCE_SELF_READ', 'View own leave balances'),
        ('00000000-0000-0000-0000-000000000267'::UUID, 'LEAVE_BALANCE_READ', 'View any employee leave balance in the tenant'),
        ('00000000-0000-0000-0000-000000000268'::UUID, 'LEAVE_BALANCE_READ_TEAM', 'View leave balances for direct and indirect reports'),
        ('00000000-0000-0000-0000-000000000269'::UUID, 'LEAVE_BALANCE_ADJUST', 'Adjust an employee leave balance'),
        ('00000000-0000-0000-0000-000000000270'::UUID, 'LEAVE_BALANCE_INITIALIZE', 'Initialize leave balances for a year')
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

-- TENANT_ADMIN and HR_ADMIN receive every Phase 7 leave permission.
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
      'LEAVE_TYPE_READ',
      'LEAVE_TYPE_WRITE',
      'LEAVE_POLICY_READ',
      'LEAVE_POLICY_WRITE',
      'LEAVE_REQUEST_SELF_CREATE',
      'LEAVE_REQUEST_SELF_READ',
      'LEAVE_REQUEST_READ',
      'LEAVE_REQUEST_READ_TEAM',
      'LEAVE_REQUEST_APPROVE',
      'LEAVE_BALANCE_SELF_READ',
      'LEAVE_BALANCE_READ',
      'LEAVE_BALANCE_READ_TEAM',
      'LEAVE_BALANCE_ADJUST',
      'LEAVE_BALANCE_INITIALIZE'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- MANAGER can use self-service, view and review team requests, and read team
-- balances. Managers cannot configure leave types or policies, initialize
-- balances, or adjust balances.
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
      'LEAVE_TYPE_READ',
      'LEAVE_POLICY_READ',
      'LEAVE_REQUEST_SELF_CREATE',
      'LEAVE_REQUEST_SELF_READ',
      'LEAVE_REQUEST_READ_TEAM',
      'LEAVE_REQUEST_APPROVE',
      'LEAVE_BALANCE_SELF_READ',
      'LEAVE_BALANCE_READ_TEAM'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- EMPLOYEE can browse leave configuration, apply for and read own leave, and
-- read own balances.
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
      'LEAVE_TYPE_READ',
      'LEAVE_POLICY_READ',
      'LEAVE_REQUEST_SELF_CREATE',
      'LEAVE_REQUEST_SELF_READ',
      'LEAVE_BALANCE_SELF_READ'
  )
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
