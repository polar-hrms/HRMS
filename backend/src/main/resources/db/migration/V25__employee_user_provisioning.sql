-- V25__employee_user_provisioning.sql
-- Phase 9 employee account provisioning (delivers D-25).
--
-- An employee may be linked to exactly one tenant user and a tenant user may
-- back at most one active employee. The tenant_user_id is NULL until HR
-- explicitly provisions the account; unprovisioned employees continue to
-- resolve self-service identity by official_email.

ALTER TABLE polar_emp.emp_employees
    ADD COLUMN tenant_user_id UUID;

ALTER TABLE polar_emp.emp_employees
    ADD CONSTRAINT fk_emp_employees_tenant_user
        FOREIGN KEY (tenant_id, tenant_user_id)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id);

CREATE UNIQUE INDEX uq_emp_employees_tenant_user
    ON polar_emp.emp_employees (tenant_id, tenant_user_id)
    WHERE tenant_user_id IS NOT NULL AND is_deleted = FALSE;

CREATE INDEX ix_emp_employees_tenant_user
    ON polar_emp.emp_employees (tenant_id, tenant_user_id)
    WHERE tenant_user_id IS NOT NULL;

-- ---------------------------------------------------------------------------
-- Phase 9 permission catalog (provisioning and self profile writes)
-- ---------------------------------------------------------------------------
-- EMPLOYEE_READ_SELF already exists from Phase 4 and remains the self read
-- permission; no duplicate EMPLOYEE_SELF_PROFILE_READ code is introduced.

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000272'::UUID,
         'EMPLOYEE_PROVISION_USER',
         'Provision and deprovision employee user accounts'),
        ('00000000-0000-0000-0000-000000000273'::UUID,
         'EMPLOYEE_SELF_PROFILE_WRITE',
         'Update own employee self-service profile')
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
JOIN polar_iam.iam_permissions p ON p.code = 'EMPLOYEE_PROVISION_USER'
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
  AND p.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p ON p.code = 'EMPLOYEE_SELF_PROFILE_WRITE'
WHERE r.tenant_id IS NULL
  AND r.code = 'EMPLOYEE'
  AND p.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
