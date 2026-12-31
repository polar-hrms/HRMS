-- GAP-M10-08 (WF-SCHED-005): destructive manual audit retention runs need a
-- dedicated permission, granted only to TENANT_ADMIN. HR_ADMIN and custom
-- scheduler operators keep SCHEDULER_JOB_RUN for the non-destructive jobs.

INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
SELECT gen_random_uuid(),
       'AUDIT_RETENTION_RUN',
       'Manually trigger the destructive audit retention job for the tenant',
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
WHERE NOT EXISTS (
    SELECT 1 FROM polar_iam.iam_permissions
    WHERE code = 'AUDIT_RETENTION_RUN' AND is_deleted = FALSE
);

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p
  ON p.code = 'AUDIT_RETENTION_RUN'
 AND p.is_deleted = FALSE
 AND p.is_active = TRUE
 AND p.status = 1
WHERE r.tenant_id IS NULL
  AND r.code = 'TENANT_ADMIN'
  AND r.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
