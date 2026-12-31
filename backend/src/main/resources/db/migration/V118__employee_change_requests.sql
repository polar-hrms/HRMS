-- V118__employee_change_requests.sql
-- GAP-M4-05: employee-initiated profile change requests with approval.

CREATE TABLE polar_emp.emp_employee_change_requests (
    change_request_id       UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id               UUID         NOT NULL,
    employee_id             UUID         NOT NULL,
    requested_by            UUID         NOT NULL,
    field_name              VARCHAR(60)  NOT NULL,
    old_value               TEXT,
    new_value               TEXT         NOT NULL,
    reason                  VARCHAR(1000),
    supporting_document_id  UUID,
    request_status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    reviewed_by             UUID,
    reviewed_at             TIMESTAMPTZ,
    review_remarks          VARCHAR(1000),
    status                  SMALLINT     NOT NULL DEFAULT 1,
    is_active               BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted              BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by              UUID         NOT NULL,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by              UUID         NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by              UUID,
    deleted_at              TIMESTAMPTZ,
    row_version             BIGINT       NOT NULL DEFAULT 1,
    remarks                 TEXT,
    CONSTRAINT pk_emp_employee_change_requests PRIMARY KEY (change_request_id),
    CONSTRAINT ck_emp_employee_change_requests_status CHECK (
        request_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')
    ),
    CONSTRAINT ck_emp_employee_change_requests_row_status CHECK (status IN (0, 1)),
    CONSTRAINT ck_emp_employee_change_requests_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_emp_employee_change_requests_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_emp_employee_change_requests_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_change_requests_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_emp_employee_change_requests_document FOREIGN KEY (supporting_document_id)
        REFERENCES polar_emp.emp_employee_documents (employee_document_id),
    CONSTRAINT uq_emp_employee_change_requests_tenant UNIQUE (tenant_id, change_request_id)
);

CREATE INDEX ix_emp_employee_change_requests_employee
    ON polar_emp.emp_employee_change_requests (tenant_id, employee_id, created_at DESC)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_emp_employee_change_requests_pending
    ON polar_emp.emp_employee_change_requests (tenant_id, request_status, created_at DESC)
    WHERE is_deleted = FALSE;

ALTER TABLE polar_emp.emp_employee_change_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_change_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_change_requests_tenant_policy
    ON polar_emp.emp_employee_change_requests
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON polar_emp.emp_employee_change_requests TO polar_runtime;

INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
VALUES
    ('00000000-0000-0000-0000-000000000316'::UUID,
     'EMPLOYEE_CHANGE_REQUEST_REVIEW',
     'Review employee profile change requests',
     '00000000-0000-0000-0000-000000000000',
     '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p
  ON p.code = 'EMPLOYEE_CHANGE_REQUEST_REVIEW'
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN', 'MANAGER')
  AND p.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

INSERT INTO polar_sys.sys_notification_templates
    (template_code, channel, locale, subject_template, body_template, description,
     created_by, updated_by)
VALUES
    ('EMPLOYEE_CHANGE_REQUEST_SUBMITTED', 'IN_APP', 'en', 'Profile change needs review',
     '{{employeeName}} requested a change to {{fieldName}}.',
     'Sent when an employee submits a profile change request',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_CHANGE_REQUEST_SUBMITTED', 'EMAIL', 'en', 'Profile change needs review',
     'Hello {{recipientName}}, {{employeeName}} requested a change to {{fieldName}}.',
     'Email counterpart of EMPLOYEE_CHANGE_REQUEST_SUBMITTED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_CHANGE_REQUEST_APPROVED', 'IN_APP', 'en', 'Profile change approved',
     'Your change request for {{fieldName}} was approved.',
     'Sent to the requester when a change request is approved',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_CHANGE_REQUEST_APPROVED', 'EMAIL', 'en', 'Profile change approved',
     'Hello {{recipientName}}, your change request for {{fieldName}} was approved.',
     'Email counterpart of EMPLOYEE_CHANGE_REQUEST_APPROVED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_CHANGE_REQUEST_REJECTED', 'IN_APP', 'en', 'Profile change rejected',
     'Your change request for {{fieldName}} was rejected. {{reason}}',
     'Sent to the requester when a change request is rejected',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_CHANGE_REQUEST_REJECTED', 'EMAIL', 'en', 'Profile change rejected',
     'Hello {{recipientName}}, your change request for {{fieldName}} was rejected. {{reason}}',
     'Email counterpart of EMPLOYEE_CHANGE_REQUEST_REJECTED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

ALTER TABLE polar_emp.emp_employee_lifecycle_events
    DROP CONSTRAINT ck_emp_employee_lifecycle_events_type;

ALTER TABLE polar_emp.emp_employee_lifecycle_events
    ADD CONSTRAINT ck_emp_employee_lifecycle_events_type CHECK (
        event_type IN (
            'PROBATION_START',
            'PROBATION_END',
            'CONFIRMATION',
            'TRANSFER',
            'PROMOTION',
            'DEMOTION',
            'SEPARATION',
            'REHIRE',
            'CONTRACT_RENEWAL',
            'PERSONAL_DETAILS'
        )
    );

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
            'EMPLOYEE_DOCUMENT_CREATED',
            'EMPLOYEE_DOCUMENT_UPDATED',
            'EMPLOYEE_DOCUMENT_DELETED',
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
            'SHIFT_SWAP_CONSENT_RECORDED',
            'SHIFT_SWAP_APPROVED',
            'SHIFT_SWAP_REJECTED',
            'SHIFT_SWAP_CANCELLED',
            'LEAVE_CARRY_FORWARD_JOB_RUN',
            'TENANT_MASTERS_SEEDED',
            'PLATFORM_MASTER_BROADCAST',
            'ORG_EMPLOYMENT_TYPES_IMPORTED',
            'LEAVE_TYPES_IMPORTED',
            'AUTH_MFA_ENROLLED',
            'AUTH_MFA_VERIFIED',
            'AUTH_MFA_DISABLED',
            'AUTH_MFA_RESET',
            'AUTH_LOGIN_SUCCESS',
            'AUTH_LOGIN_FAILED',
            'AUTH_LOCKED',
            'AUTH_LOGOUT',
            'AUTH_PASSWORD_RESET_REQUESTED',
            'AUTH_PASSWORD_RESET',
            'AUTH_EMAIL_VERIFIED',
            'AUTH_EMAIL_VERIFICATION_RESENT',
            'AUTH_UNLOCKED',
            'PLATFORM_FEATURE_CREATED',
            'PLATFORM_FEATURE_UPDATED',
            'PLATFORM_PLAN_CREATED',
            'PLATFORM_PLAN_UPDATED',
            'PLATFORM_SUBSCRIPTION_ASSIGNED',
            'PLATFORM_WORKFLOW_TEMPLATE_CREATED',
            'PLATFORM_WORKFLOW_TEMPLATE_UPDATED',
            'PLATFORM_NOTIFICATION_TEMPLATE_CREATED',
            'PLATFORM_NOTIFICATION_TEMPLATE_UPDATED',
            'PRIVACY_NOTICE_ACCEPTED',
            'PRIVACY_NOTICE_WITHDRAWN',
            'PRIVACY_NOTICE_PUBLISHED',
            'PERSONAL_DATA_EXPORT_REQUESTED',
            'PERSONAL_DATA_EXPORT_COMPLETED',
            'PERSONAL_DATA_EXPORT_DOWNLOADED',
            'ERASURE_REQUESTED',
            'ERASURE_APPROVED',
            'ERASURE_REJECTED',
            'ERASURE_COMPLETED',
            'RETENTION_CONFIG_UPDATED',
            'RETENTION_PURGE_COMPLETED',
            'BREACH_INCIDENT_RECORDED',
            'BREACH_INCIDENT_UPDATED',
            'BREACH_INCIDENT_NOTIFIED',
            'BREACH_INCIDENT_CLOSED',
            'BREACH_DEADLINE_REMINDER_SENT',
            'EMPLOYEE_CATEGORY_CREATED',
            'EMPLOYEE_CATEGORY_UPDATED',
            'ESTABLISHMENT_TYPE_CREATED',
            'ESTABLISHMENT_TYPE_UPDATED',
            'EMPLOYEE_IMPORT_STARTED',
            'EMPLOYEE_IMPORT_COMPLETED',
            'EMPLOYEE_BULK_UPDATED',
            'ATTENDANCE_MUSTER_EXPORTED',
            'REPORT_VIEWED',
            'REPORT_EXPORTED',
            'AUDIT_EXPORTED',
            'EMPLOYEE_DOCUMENT_FILE_UPLOADED',
            'EMPLOYEE_DOCUMENT_FILE_DELETED',
            'SUBSCRIPTION_PLAN_CHANGED',
            'TENANT_OFFBOARD_SCHEDULED',
            'TENANT_OFFBOARD_ARCHIVED',
            'TENANT_OFFBOARD_PURGED',
            'TENANT_EXPORT_REQUESTED',
            'TENANT_EXPORT_COMPLETED',
            'LEAVE_APPROVED_CANCELLED',
            'LEAVE_ESCALATED',
            'DELEGATION_CREATED',
            'DELEGATION_REVOKED',
            'AUTH_PASSWORD_CHANGED',
            'CUSTOM_FIELD_CREATED',
            'CUSTOM_FIELD_UPDATED',
            'CUSTOM_FIELD_DEACTIVATED',
            'ONBOARDING_TEMPLATE_ITEM_CREATED',
            'ONBOARDING_TEMPLATE_ITEM_UPDATED',
            'ONBOARDING_TEMPLATE_ITEM_DELETED',
            'ONBOARDING_TASK_CREATED',
            'ONBOARDING_TASK_COMPLETED',
            'ONBOARDING_TASK_REOPENED',
            'EMPLOYEE_CHANGE_REQUEST_CREATED',
            'EMPLOYEE_CHANGE_REQUEST_APPROVED',
            'EMPLOYEE_CHANGE_REQUEST_REJECTED',
            'EMPLOYEE_CHANGE_REQUEST_CANCELLED'
        )
    );
