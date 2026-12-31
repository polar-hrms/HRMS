-- V83__leave_request_override_permission.sql
-- PA-09: overriding a leave approval stage is an explicit permission. Grant it
-- to TENANT_ADMIN and HR_ADMIN only; a custom role with read and approve no
-- longer inherits the override.

INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
SELECT gen_random_uuid(),
       'LEAVE_REQUEST_OVERRIDE',
       'Override any leave approval stage',
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
WHERE NOT EXISTS (
    SELECT 1 FROM polar_iam.iam_permissions
    WHERE code = 'LEAVE_REQUEST_OVERRIDE' AND is_deleted = FALSE
);

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p
  ON p.code = 'LEAVE_REQUEST_OVERRIDE'
 AND p.is_deleted = FALSE
 AND p.is_active = TRUE
 AND p.status = 1
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
  AND r.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
