-- V70__phase13_backfill_and_seed.sql
-- Phase 13 data migration and seeding.
--
-- 1. Extend the audit action whitelist with every Phase 13 action.
-- 2. Map existing tenant leave policies to global leave categories.
-- 3. Seed the two Phase 13 workflow templates and their ordered steps.
-- 4. Create a default approval workflow for every existing active policy.
-- 5. Seed shift-swap permissions for employees and reviewers.
--
-- Every step is idempotent so the migration can be replayed on a tenant copy.

-- ---------------------------------------------------------------------------
-- Audit actions
-- ---------------------------------------------------------------------------
ALTER TABLE polar_audit.audit_events
    DROP CONSTRAINT ck_audit_events_action;

ALTER TABLE polar_audit.audit_events
    ADD CONSTRAINT ck_audit_events_action CHECK (
        action IN (
            'TENANT_CREATED',
            'TENANT_SUSPENDED',
            'TENANT_ACTIVATED',
            'TENANT_DELETED',
            'EMPLOYEE_CREATED',
            'EMPLOYEE_UPDATED',
            'EMPLOYEE_DEACTIVATED',
            'EMPLOYEE_USER_PROVISIONED',
            'EMPLOYEE_USER_DEPROVISIONED',
            'ATTENDANCE_MANUAL_ENTRY',
            'ATTENDANCE_CORRECTED',
            'ATTENDANCE_REGULARIZATION_APPROVED',
            'ATTENDANCE_REGULARIZATION_REJECTED',
            'ATTENDANCE_PERIOD_LOCKED',
            'ATTENDANCE_PERIOD_REOPENED',
            'PERIOD_ABSENT_JOB_RUN',
            'LEAVE_TYPE_CREATED',
            'LEAVE_TYPE_UPDATED',
            'LEAVE_TYPE_DELETED',
            'LEAVE_POLICY_CREATED',
            'LEAVE_POLICY_UPDATED',
            'LEAVE_POLICY_DELETED',
            'LEAVE_APPLIED',
            'LEAVE_APPROVED',
            'LEAVE_REJECTED',
            'LEAVE_CANCELLED',
            'LEAVE_BALANCE_ADJUSTED',
            'LEAVE_ACCRUAL_JOB_RUN',
            'SHIFT_CREATED',
            'SHIFT_UPDATED',
            'SHIFT_STATUS_CHANGED',
            'SHIFT_DELETED',
            'SHIFT_ASSIGNED',
            'SHIFT_ASSIGNMENT_ENDED',
            'ORG_SETTINGS_CHANGED',
            'ORG_DEPARTMENT_CREATED',
            'ORG_DEPARTMENT_UPDATED',
            'ORG_DEPARTMENT_DELETED',
            'ORG_DESIGNATION_CREATED',
            'ORG_DESIGNATION_UPDATED',
            'ORG_DESIGNATION_DELETED',
            'ORG_BRANCH_CREATED',
            'ORG_BRANCH_UPDATED',
            'ORG_BRANCH_DELETED',
            'ORG_WORK_LOCATION_CREATED',
            'ORG_WORK_LOCATION_UPDATED',
            'ORG_WORK_LOCATION_DELETED',
            'ORG_EMPLOYMENT_TYPE_CREATED',
            'ORG_EMPLOYMENT_TYPE_UPDATED',
            'ORG_EMPLOYMENT_TYPE_DELETED',
            'HOLIDAY_CREATED',
            'HOLIDAY_UPDATED',
            'HOLIDAY_DELETED',
            'ROLE_CHANGED',
            'SCHEDULER_JOB_TRIGGERED',
            'AUDIT_RETENTION_PURGE',
            'ORG_DIVISION_CREATED',
            'ORG_DIVISION_UPDATED',
            'ORG_DIVISION_DELETED',
            'ORG_TEAM_CREATED',
            'ORG_TEAM_UPDATED',
            'ORG_TEAM_DELETED',
            'ORG_TEAM_MEMBER_ADDED',
            'ORG_TEAM_MEMBER_REMOVED',
            'ORG_JOB_GRADE_CREATED',
            'ORG_JOB_GRADE_UPDATED',
            'ORG_JOB_GRADE_DELETED',
            'ORG_COST_CENTER_CREATED',
            'ORG_COST_CENTER_UPDATED',
            'ORG_COST_CENTER_DELETED',
            'ORG_POSITION_CREATED',
            'ORG_POSITION_UPDATED',
            'ORG_POSITION_FILLED',
            'ORG_POSITION_VACATED',
            'ORG_POSITION_DELETED',
            'EMPLOYEE_EDUCATION_CREATED',
            'EMPLOYEE_EDUCATION_UPDATED',
            'EMPLOYEE_EDUCATION_DELETED',
            'EMPLOYEE_FAMILY_CREATED',
            'EMPLOYEE_FAMILY_UPDATED',
            'EMPLOYEE_FAMILY_DELETED',
            'BANK_ACCOUNT_CREATED',
            'BANK_ACCOUNT_UPDATED',
            'BANK_ACCOUNT_VERIFIED',
            'BANK_ACCOUNT_DELETED',
            'BANK_ACCOUNT_VIEWED',
            'STATUTORY_ID_CREATED',
            'STATUTORY_ID_UPDATED',
            'STATUTORY_ID_VERIFIED',
            'STATUTORY_ID_DELETED',
            'STATUTORY_ID_VIEWED',
            'EMPLOYEE_LIFECYCLE_EVENT_RECORDED',
            'EMPLOYEE_PROBATION_REVIEWED',
            'EMPLOYEE_EXIT_INITIATED',
            'EMPLOYEE_EXIT_CLEARANCE_UPDATED',
            -- Phase 13 advanced time and leave
            'OVERTIME_POLICY_UPDATED',
            'OVERTIME_APPROVED',
            'OVERTIME_REJECTED',
            'OVERTIME_CALCULATION_JOB_RUN',
            'MISSING_PUNCH_DETECTION_JOB_RUN',
            'MISSING_PUNCH_REGULARIZED',
            'MISSING_PUNCH_IGNORED',
            'LEAVE_WORKFLOW_UPDATED',
            'LEAVE_APPROVAL_STAGE_APPROVED',
            'LEAVE_ENCASHMENT_POLICY_UPDATED',
            'LEAVE_ENCASHMENT_REQUESTED',
            'LEAVE_ENCASHMENT_APPROVED',
            'LEAVE_ENCASHMENT_REJECTED',
            'LEAVE_ENCASHMENT_PROCESSED',
            'MATERNITY_PATERNITY_POLICY_UPDATED',
            'SHIFT_ROTATION_PATTERN_CREATED',
            'SHIFT_ROTATION_PATTERN_UPDATED',
            'SHIFT_ROTATION_PATTERN_DELETED',
            'SHIFT_ROTATION_ASSIGNED',
            'SHIFT_SWAP_REQUESTED',
            'SHIFT_SWAP_APPROVED',
            'SHIFT_SWAP_REJECTED',
            'SHIFT_SWAP_CANCELLED',
            'LEAVE_CARRY_FORWARD_JOB_RUN'
        )
    );

-- ---------------------------------------------------------------------------
-- Leave category mapping
-- ---------------------------------------------------------------------------
UPDATE polar_lev.lev_leave_policies p
SET leave_category_id = c.leave_category_id
FROM polar_lev.lev_leave_types t
JOIN polar_sys.sys_leave_categories c
  ON c.code = CASE
        WHEN UPPER(t.leave_type_name) LIKE '%MATERNITY%' THEN 'MATERNITY'
        WHEN UPPER(t.leave_type_name) LIKE '%PATERNITY%' THEN 'PATERNITY'
        WHEN UPPER(t.leave_type_name) LIKE '%COMPENSATORY%' THEN 'COMPENSATORY'
        WHEN UPPER(t.leave_type_name) LIKE '%COMP-OFF%' THEN 'COMPENSATORY'
        WHEN UPPER(t.leave_type_name) LIKE '%COMP OFF%' THEN 'COMPENSATORY'
        WHEN UPPER(t.leave_type_name) LIKE '%BEREAVEMENT%' THEN 'BEREAVEMENT'
        WHEN UPPER(t.leave_type_name) LIKE '%MARRIAGE%' THEN 'MARRIAGE'
        WHEN UPPER(t.leave_type_name) LIKE '%STUDY%' THEN 'STUDY'
        WHEN UPPER(t.leave_type_name) LIKE '%SICK%' THEN 'SICK'
        WHEN UPPER(t.leave_type_name) LIKE '%CASUAL%' THEN 'CASUAL'
        WHEN UPPER(t.leave_type_name) LIKE '%EARNED%' THEN 'EARNED'
        WHEN UPPER(t.leave_type_name) LIKE '%PRIVILEGE%' THEN 'EARNED'
        WHEN UPPER(t.leave_type_name) LIKE '%UNPAID%' THEN 'UNPAID'
        WHEN UPPER(t.leave_type_name) LIKE '%LOSS OF PAY%' THEN 'UNPAID'
        WHEN UPPER(t.leave_type_code) IN ('CL') THEN 'CASUAL'
        WHEN UPPER(t.leave_type_code) IN ('SL') THEN 'SICK'
        WHEN UPPER(t.leave_type_code) IN ('EL', 'PL', 'EARNED') THEN 'EARNED'
        WHEN UPPER(t.leave_type_code) IN ('ML') THEN 'MATERNITY'
        WHEN UPPER(t.leave_type_code) IN ('PTL') THEN 'PATERNITY'
        WHEN UPPER(t.leave_type_code) IN ('CO', 'COMP', 'COMP_OFF') THEN 'COMPENSATORY'
        WHEN UPPER(t.leave_type_code) IN ('LWP', 'UNPAID') THEN 'UNPAID'
        ELSE NULL
      END
WHERE p.leave_type_id = t.leave_type_id
  AND p.tenant_id = t.tenant_id
  AND p.leave_category_id IS NULL
  AND c.is_deleted = FALSE;

-- ---------------------------------------------------------------------------
-- Workflow templates
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_workflow_templates
    (template_code, name, entity_type, version, description, is_default,
     created_by, updated_by)
VALUES
    ('STANDARD_SINGLE_STAGE', 'Standard single-stage leave approval',
     'LEAVE_REQUEST', 1, 'Reporting-manager approval only', TRUE,
     '00000000-0000-0000-0000-000000000000',
     '00000000-0000-0000-0000-000000000000'),
    ('MULTI_STAGE_MANAGER_HR', 'Manager then HR leave approval',
     'LEAVE_REQUEST', 1, 'Sequential manager approval followed by HR', FALSE,
     '00000000-0000-0000-0000-000000000000',
     '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_workflow_steps
    (template_id, step_order, step_name, approver_type, approver_resolver_config,
     is_mandatory, escalation_hours, created_by, updated_by)
SELECT t.template_id, s.step_order, s.step_name, s.approver_type,
       s.config::JSONB, TRUE, s.escalation_hours,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_sys.sys_workflow_templates t
JOIN (VALUES
    ('STANDARD_SINGLE_STAGE', 1, 'Reporting manager approval', 'MANAGER', '{}', 48),
    ('MULTI_STAGE_MANAGER_HR', 1, 'Reporting manager approval', 'MANAGER', '{}', 48),
    ('MULTI_STAGE_MANAGER_HR', 2, 'HR approval', 'HR', '{}', 48)
) AS s(template_code, step_order, step_name, approver_type, config, escalation_hours)
  ON s.template_code = t.template_code
WHERE NOT EXISTS (
    SELECT 1 FROM polar_sys.sys_workflow_steps ws
    WHERE ws.template_id = t.template_id
      AND ws.step_order = s.step_order
      AND ws.is_deleted = FALSE
);

-- ---------------------------------------------------------------------------
-- Default workflows for existing policies
-- ---------------------------------------------------------------------------
INSERT INTO polar_lev.lev_leave_approval_workflows
    (workflow_id, tenant_id, leave_policy_id, workflow_template_id, version,
     created_by, updated_by)
SELECT gen_random_uuid(), p.tenant_id, p.leave_policy_id, t.template_id, 1,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_lev.lev_leave_policies p
JOIN polar_sys.sys_workflow_templates t
  ON t.template_code = CASE
        WHEN p.requires_hr_final_approval THEN 'MULTI_STAGE_MANAGER_HR'
        ELSE 'STANDARD_SINGLE_STAGE'
      END
WHERE p.is_deleted = FALSE
  AND p.is_active = TRUE
  AND NOT EXISTS (
      SELECT 1 FROM polar_lev.lev_leave_approval_workflows w
      WHERE w.tenant_id = p.tenant_id
        AND w.leave_policy_id = p.leave_policy_id
        AND w.is_deleted = FALSE
        AND w.is_active = TRUE
  );

INSERT INTO polar_lev.lev_leave_approval_stages
    (tenant_id, workflow_id, stage_order, stage_name, approver_type,
     approver_config, is_mandatory, escalation_hours,
     auto_approve_on_escalation, created_by, updated_by)
SELECT w.tenant_id, w.workflow_id, 1, 'Reporting manager approval', 'MANAGER',
       '{}'::JSONB, TRUE, 48, FALSE,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_lev.lev_leave_approval_workflows w
WHERE w.is_deleted = FALSE
  AND w.is_active = TRUE
  AND NOT EXISTS (
      SELECT 1 FROM polar_lev.lev_leave_approval_stages s
      WHERE s.workflow_id = w.workflow_id AND s.is_deleted = FALSE
  );

INSERT INTO polar_lev.lev_leave_approval_stages
    (tenant_id, workflow_id, stage_order, stage_name, approver_type,
     approver_config, is_mandatory, escalation_hours,
     auto_approve_on_escalation, created_by, updated_by)
SELECT w.tenant_id, w.workflow_id, 2, 'HR approval', 'HR',
       '{}'::JSONB, TRUE, 48, FALSE,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_lev.lev_leave_approval_workflows w
JOIN polar_lev.lev_leave_policies p
  ON p.tenant_id = w.tenant_id AND p.leave_policy_id = w.leave_policy_id
WHERE w.is_deleted = FALSE
  AND w.is_active = TRUE
  AND p.requires_hr_final_approval = TRUE
  AND NOT EXISTS (
      SELECT 1 FROM polar_lev.lev_leave_approval_stages s
      WHERE s.workflow_id = w.workflow_id
        AND s.stage_order = 2
        AND s.is_deleted = FALSE
  );

-- ---------------------------------------------------------------------------
-- Shift swap permissions
-- ---------------------------------------------------------------------------
WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000275'::UUID,
         'SHIFT_SWAP_CREATE', 'Request a shift swap with a colleague'),
        ('00000000-0000-0000-0000-000000000276'::UUID,
         'SHIFT_SWAP_REVIEW', 'Review and approve shift swap requests')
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
JOIN polar_iam.iam_permissions p
  ON p.code IN ('SHIFT_SWAP_CREATE', 'SHIFT_SWAP_REVIEW')
WHERE r.tenant_id IS NULL
  AND (
      (p.code = 'SHIFT_SWAP_CREATE'
          AND r.code IN ('EMPLOYEE', 'MANAGER', 'HR_ADMIN', 'TENANT_ADMIN'))
      OR
      (p.code = 'SHIFT_SWAP_REVIEW'
          AND r.code IN ('MANAGER', 'HR_ADMIN', 'TENANT_ADMIN'))
  )
  AND p.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
