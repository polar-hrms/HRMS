-- V85__workflow_notifications_and_remediation.sql
-- Remediation of docs/audit/WORKFLOW_AUDIT.md.
--   1. In-app notification inbox + email outbox (tenant-owned, RLS).
--   2. NOTIFICATION_READ permission for TENANT_ADMIN, HR_ADMIN, MANAGER, EMPLOYEE.
--   3. Workflow notification templates (IN_APP + EMAIL) for leave, attendance
--      regularization, shift, employee lifecycle/exit, and tenant status.
--   4. New audit actions: regularization submitted/cancelled, employee exit
--      completed, employee deleted, shift rotation ended.
--   5. Platform status events: status change records a platform-scoped audit row
--      with the existing TENANT_SUSPENDED / TENANT_ACTIVATED action.

GRANT USAGE ON SCHEMA polar_notif TO polar_runtime;

CREATE TABLE polar_notif.notif_notifications (
    notification_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL,
    user_id         UUID         NOT NULL,
    template_code   VARCHAR(80)  NOT NULL,
    title           VARCHAR(255) NOT NULL,
    body            TEXT         NOT NULL,
    entity_type     VARCHAR(40),
    entity_id       UUID,
    action_url      VARCHAR(255),
    is_read         BOOLEAN      NOT NULL DEFAULT FALSE,
    read_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_notif_notifications PRIMARY KEY (notification_id),
    CONSTRAINT fk_notif_notifications_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_notif_notifications_user FOREIGN KEY (tenant_id, user_id)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT ck_notif_notifications_code CHECK (template_code ~ '^[A-Z0-9_]+$'),
    CONSTRAINT ck_notif_notifications_read CHECK (is_read = (read_at IS NOT NULL))
);

-- One inbox row per user per workflow event. Retries and duplicate emitters
-- are idempotent (insert ... on conflict do nothing).
CREATE UNIQUE INDEX uq_notif_notifications_dedupe
    ON polar_notif.notif_notifications
        (tenant_id, user_id, template_code, entity_type, entity_id);

CREATE INDEX ix_notif_notifications_inbox
    ON polar_notif.notif_notifications (tenant_id, user_id, is_read, created_at DESC);

ALTER TABLE polar_notif.notif_notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_notif.notif_notifications FORCE ROW LEVEL SECURITY;

CREATE POLICY notif_notifications_tenant_policy
    ON polar_notif.notif_notifications
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_notif.notif_notifications TO polar_runtime;

CREATE TABLE polar_notif.notif_outbox (
    outbox_id     UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id     UUID        NOT NULL,
    user_id       UUID        NOT NULL,
    template_code VARCHAR(80) NOT NULL,
    entity_type   VARCHAR(40),
    entity_id     UUID,
    subject       VARCHAR(255),
    body          TEXT        NOT NULL,
    status        VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts      INTEGER     NOT NULL DEFAULT 0,
    last_error    VARCHAR(500),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at       TIMESTAMPTZ,
    CONSTRAINT pk_notif_outbox PRIMARY KEY (outbox_id),
    CONSTRAINT fk_notif_outbox_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_notif_outbox_user FOREIGN KEY (tenant_id, user_id)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT ck_notif_outbox_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);

CREATE UNIQUE INDEX uq_notif_outbox_dedupe
    ON polar_notif.notif_outbox
        (tenant_id, user_id, template_code, entity_type, entity_id);

CREATE INDEX ix_notif_outbox_status
    ON polar_notif.notif_outbox (tenant_id, status, created_at);

ALTER TABLE polar_notif.notif_outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_notif.notif_outbox FORCE ROW LEVEL SECURITY;

CREATE POLICY notif_outbox_tenant_policy
    ON polar_notif.notif_outbox
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_notif.notif_outbox TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Permission: read own notifications (granted to every standard tenant role)
-- ---------------------------------------------------------------------------
INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
SELECT gen_random_uuid(),
       'NOTIFICATION_READ',
       'View and mark read own in-app notifications',
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
WHERE NOT EXISTS (
    SELECT 1 FROM polar_iam.iam_permissions
    WHERE code = 'NOTIFICATION_READ' AND is_deleted = FALSE
);

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p
  ON p.code = 'NOTIFICATION_READ'
 AND p.is_deleted = FALSE
 AND p.is_active = TRUE
 AND p.status = 1
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN', 'MANAGER', 'EMPLOYEE')
  AND r.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

-- ---------------------------------------------------------------------------
-- Notification templates for workflow events. Platform defaults; tenants may
-- override through the existing tenant_notification_templates table.
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_notification_templates
    (template_code, channel, locale, subject_template, body_template, description, created_by, updated_by)
VALUES
    ('LEAVE_APPROVED', 'IN_APP', 'en', 'Leave approved',
     'Your leave request for {{startDate}} was approved.', 'In-app counterpart of LEAVE_APPROVED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_REJECTED', 'IN_APP', 'en', 'Leave rejected',
     'Your leave request for {{startDate}} was rejected. {{reason}}', 'In-app counterpart of LEAVE_REJECTED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_APPROVAL_PENDING', 'IN_APP', 'en', 'Leave request needs review',
     '{{employeeName}} requested leave from {{startDate}} to {{endDate}}.', 'In-app counterpart of LEAVE_APPROVAL_PENDING',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_SUBMITTED', 'IN_APP', 'en', 'Leave request submitted',
     'Your leave request from {{startDate}} to {{endDate}} is pending approval.', 'Confirmation to the applicant on submit',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_CANCELLED', 'IN_APP', 'en', 'Leave request cancelled',
     '{{employeeName}} cancelled the leave request from {{startDate}} to {{endDate}}.', 'Sent when a leave request is cancelled',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_CANCELLED', 'EMAIL', 'en', 'Leave request cancelled',
     'Hello {{recipientName}}, {{employeeName}} cancelled the leave request from {{startDate}} to {{endDate}}.', 'Email counterpart of LEAVE_CANCELLED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_REGULARIZATION_PENDING', 'IN_APP', 'en', 'Attendance correction needs review',
     '{{employeeName}} requested an attendance correction for {{attendanceDate}}.', 'In-app counterpart of ATTENDANCE_REGULARIZATION_PENDING',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_REGULARIZATION_APPROVED', 'IN_APP', 'en', 'Attendance correction approved',
     'Your attendance correction for {{attendanceDate}} was approved.', 'Sent to the owner on approval',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_REGULARIZATION_APPROVED', 'EMAIL', 'en', 'Attendance correction approved',
     'Hello {{recipientName}}, your attendance correction for {{attendanceDate}} was approved.', 'Email counterpart of regularization approval',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_REGULARIZATION_REJECTED', 'IN_APP', 'en', 'Attendance correction rejected',
     'Your attendance correction for {{attendanceDate}} was rejected. {{reason}}', 'Sent to the owner on rejection',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_REGULARIZATION_REJECTED', 'EMAIL', 'en', 'Attendance correction rejected',
     'Hello {{recipientName}}, your attendance correction for {{attendanceDate}} was rejected. {{reason}}', 'Email counterpart of regularization rejection',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_REGULARIZATION_CANCELLED', 'IN_APP', 'en', 'Attendance correction cancelled',
     '{{employeeName}} cancelled the attendance correction for {{attendanceDate}}.', 'Sent to reviewers on cancellation',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SHIFT_ASSIGNED', 'IN_APP', 'en', 'Shift assigned',
     'Your shift was updated for {{date}}.', 'Sent when a shift assignment is created',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SHIFT_SWAP_REQUESTED', 'IN_APP', 'en', 'Shift swap requested',
     '{{employeeName}} requested a shift swap for {{swapDate}}.', 'Sent to the target employee and reviewers',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SHIFT_SWAP_APPROVED', 'IN_APP', 'en', 'Shift swap approved',
     'The shift swap for {{swapDate}} was approved.', 'Sent to both employees on approval',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SHIFT_SWAP_REJECTED', 'IN_APP', 'en', 'Shift swap rejected',
     'The shift swap for {{swapDate}} was rejected. {{reason}}', 'Sent to both employees on rejection',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_USER_PROVISIONED', 'IN_APP', 'en', 'Employee account created',
     'Your login account was created. Check your email for the onboarding link.', 'Sent to the employee on provisioning',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_USER_DEPROVISIONED', 'IN_APP', 'en', 'Employee account deprovisioned',
     '{{employeeName}} had their login access removed.', 'Sent to HR on deprovisioning',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_LIFECYCLE_RECORDED', 'IN_APP', 'en', 'Employee lifecycle event',
     '{{eventType}} was recorded for {{employeeName}} on {{eventDate}}.', 'Sent to the employee and HR on lifecycle events',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_EXIT_INITIATED', 'IN_APP', 'en', 'Exit process initiated',
     'An exit process was initiated for {{employeeName}}.', 'Sent to the employee, manager and HR',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_EXIT_COMPLETED', 'IN_APP', 'en', 'Exit process completed',
     'The exit process for {{employeeName}} was completed.', 'Sent to the employee, manager and HR',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_EXIT_COMPLETED', 'EMAIL', 'en', 'Exit process completed',
     'Hello {{recipientName}}, the exit process for {{employeeName}} was completed.', 'Email counterpart of exit completion',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('TENANT_SUSPENDED', 'IN_APP', 'en', 'Workspace suspended',
     'Your workspace was suspended. {{reason}}', 'Sent to tenant administrators on suspension',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('TENANT_SUSPENDED', 'EMAIL', 'en', 'Workspace suspended',
     'Hello {{recipientName}}, your workspace was suspended. {{reason}}', 'Email counterpart of tenant suspension',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('TENANT_ACTIVATED', 'IN_APP', 'en', 'Workspace activated',
     'Your workspace was activated.', 'Sent to tenant administrators on activation',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('TENANT_ACTIVATED', 'EMAIL', 'en', 'Workspace activated',
     'Hello {{recipientName}}, your workspace was activated.', 'Email counterpart of tenant activation',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

-- ---------------------------------------------------------------------------
-- Audit action whitelist: existing list plus remediation actions.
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
            'EMPLOYEE_DELETED',
            'EMPLOYEE_USER_PROVISIONED',
            'EMPLOYEE_USER_DEPROVISIONED',
            'ATTENDANCE_MANUAL_ENTRY',
            'ATTENDANCE_CORRECTED',
            'ATTENDANCE_REGULARIZATION_SUBMITTED',
            'ATTENDANCE_REGULARIZATION_APPROVED',
            'ATTENDANCE_REGULARIZATION_REJECTED',
            'ATTENDANCE_REGULARIZATION_CANCELLED',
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
            'EMPLOYEE_EXIT_COMPLETED',
            'OVERTIME_POLICY_UPDATED',
            'OVERTIME_APPROVED',
            'OVERTIME_REJECTED',
            'OVERTIME_CALCULATION_JOB_RUN',
            'MISSING_PUNCH_DETECTION_JOB_RUN',
            'MISSING_PUNCH_REGULARIZED',
            'MISSING_PUNCH_IGNORED',
            'LEAVE_WORKFLOW_UPDATED',
            'LEAVE_APPROVAL_STAGE_APPROVED',
            'LEAVE_APPROVAL_OVERRIDDEN',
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
            'SHIFT_ROTATION_ENDED',
            'SHIFT_SWAP_REQUESTED',
            'SHIFT_SWAP_APPROVED',
            'SHIFT_SWAP_REJECTED',
            'SHIFT_SWAP_CANCELLED',
            'LEAVE_CARRY_FORWARD_JOB_RUN',
            'TENANT_MASTERS_SEEDED',
            'PLATFORM_MASTER_BROADCAST',
            'ORG_EMPLOYMENT_TYPES_IMPORTED',
            'LEAVE_TYPES_IMPORTED'
        )
    );
