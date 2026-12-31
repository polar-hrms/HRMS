-- V78__tenant_admin_permission_parity.sql
-- README §5.3 gives TENANT_ADMIN access to every permitted tenant HR module
-- and makes it the supervisor of HR administrators. Six legacy management
-- permissions (EMPLOYEE_MANAGE, DEPARTMENT_MANAGE, DESIGNATION_MANAGE,
-- ATTENDANCE_MANAGE, LEAVE_POLICY_MANAGE, SHIFT_MANAGE) were granted to
-- HR_ADMIN only, leaving HR_ADMIN with more permissions than the tenant
-- administrator. This grants TENANT_ADMIN the same catalogue.
--
-- Additive and idempotent: existing grants are never removed or edited.

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT ta.role_id,
       hrp.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles ta
JOIN polar_iam.iam_roles hr
  ON hr.tenant_id IS NULL
 AND hr.code = 'HR_ADMIN'
 AND hr.is_deleted = FALSE
JOIN polar_iam.iam_role_permissions hrp
  ON hrp.role_id = hr.role_id
 AND hrp.is_deleted = FALSE
JOIN polar_iam.iam_permissions p
  ON p.permission_id = hrp.permission_id
 AND p.is_deleted = FALSE
WHERE ta.tenant_id IS NULL
  AND ta.code = 'TENANT_ADMIN'
  AND ta.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1
      FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = ta.role_id
        AND rp.permission_id = hrp.permission_id
        AND rp.is_deleted = FALSE
  );
