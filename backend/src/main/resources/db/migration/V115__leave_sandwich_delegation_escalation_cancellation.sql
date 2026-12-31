-- V115__leave_sandwich_delegation_escalation_cancellation.sql
-- GAP-M6-02 sandwich rule flag, GAP-M6-04 approval delegations,
-- GAP-M6-05 approved leave cancellation audit, GAP-M6-06 escalation job.

ALTER TABLE polar_lev.lev_leave_policies
    ADD COLUMN sandwich_rule_enabled BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE polar_lev.lev_approval_delegations (
    delegation_id          UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id              UUID         NOT NULL,
    delegator_employee_id  UUID         NOT NULL,
    delegate_employee_id   UUID         NOT NULL,
    permission             VARCHAR(60)  NOT NULL DEFAULT 'LEAVE_REQUEST_APPROVE',
    start_date             DATE         NOT NULL,
    end_date               DATE         NOT NULL,
    reason                 VARCHAR(500),
    status                 SMALLINT     NOT NULL DEFAULT 1,
    is_active              BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted             BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by             UUID         NOT NULL,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by             UUID         NOT NULL,
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by             UUID,
    deleted_at             TIMESTAMPTZ,
    row_version            BIGINT       NOT NULL DEFAULT 1,
    remarks                TEXT,
    CONSTRAINT pk_lev_approval_delegations PRIMARY KEY (delegation_id),
    CONSTRAINT ck_lev_approval_delegations_dates CHECK (start_date <= end_date),
    CONSTRAINT ck_lev_approval_delegations_not_self CHECK (
        delegator_employee_id <> delegate_employee_id
    ),
    CONSTRAINT ck_lev_approval_delegations_status CHECK (status IN (0, 1)),
    CONSTRAINT ck_lev_approval_delegations_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_approval_delegations_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_approval_delegations_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_lev_approval_delegations_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_approval_delegations_delegator
        FOREIGN KEY (tenant_id, delegator_employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_lev_approval_delegations_delegate
        FOREIGN KEY (tenant_id, delegate_employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE INDEX ix_lev_approval_delegations_delegate
    ON polar_lev.lev_approval_delegations
        (tenant_id, delegate_employee_id, start_date, end_date)
    WHERE is_deleted = FALSE AND is_active = TRUE;

CREATE INDEX ix_lev_approval_delegations_delegator
    ON polar_lev.lev_approval_delegations
        (tenant_id, delegator_employee_id, start_date, end_date)
    WHERE is_deleted = FALSE AND is_active = TRUE;

ALTER TABLE polar_lev.lev_approval_delegations ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_approval_delegations FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_approval_delegations_tenant_policy
    ON polar_lev.lev_approval_delegations
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON polar_lev.lev_approval_delegations
    TO polar_runtime;

ALTER TABLE polar_lev.lev_leave_approvals
    DROP CONSTRAINT ck_lev_leave_approvals_action;
ALTER TABLE polar_lev.lev_leave_approvals
    ADD CONSTRAINT ck_lev_leave_approvals_action CHECK (
        action IN ('APPROVED', 'REJECTED', 'CANCELLED', 'OVERRIDE', 'ESCALATED')
    );

-- Escalation auto-approval records the zero system actor. The human audit
-- trail is kept in audit_events (actor_type = SYSTEM); leave the approval row
-- free of the tenant-user foreign key so system actions can be recorded.
ALTER TABLE polar_lev.lev_leave_approvals
    DROP CONSTRAINT fk_lev_leave_approvals_acted_by;

ALTER TABLE polar_lev.lev_leave_requests
    DROP CONSTRAINT fk_lev_leave_requests_reviewed_by;

-- Scheduled escalation writes attendance history with the zero system actor.
ALTER TABLE polar_att.att_attendance_history
    DROP CONSTRAINT fk_att_attendance_history_changed_by;

ALTER TABLE polar_sys.sys_job_runs
    DROP CONSTRAINT ck_sys_job_runs_job_name;
ALTER TABLE polar_sys.sys_job_runs
    ADD CONSTRAINT ck_sys_job_runs_job_name CHECK (
        job_name IN (
            'AUTO_ABSENT_MARKER',
            'LEAVE_ACCRUAL',
            'AUDIT_RETENTION',
            'DATA_RETENTION',
            'BREACH_DEADLINE_REMINDER',
            'LEAVE_CARRY_FORWARD',
            'OVERTIME_CALCULATION',
            'MISSING_PUNCH_DETECTION',
            'NOTIFICATION_RETRY',
            'DOCUMENT_EXPIRY_ALERTS',
            'LEAVE_ESCALATION_SCAN'
        )
    );

INSERT INTO polar_sys.sys_notification_templates
    (template_code, channel, locale, subject_template, body_template, description,
     created_by, updated_by)
VALUES
    ('LEAVE_ESCALATED', 'IN_APP', 'en', 'Leave approval escalated',
     'Leave request {{leaveRequestId}} for {{employeeName}} ({{startDate}} to {{endDate}}) has been escalated.',
     'Sent when a leave approval stage crosses its escalation threshold',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_ESCALATED', 'EMAIL', 'en', 'Leave approval escalated',
     'Hello {{recipientName}}, leave request {{leaveRequestId}} for {{employeeName}} ({{startDate}} to {{endDate}}) has been escalated.',
     'Email counterpart of LEAVE_ESCALATED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_APPROVED_CANCELLED', 'IN_APP', 'en', 'Approved leave cancelled',
     'Approved leave request {{leaveRequestId}} for {{employeeName}} ({{startDate}} to {{endDate}}) was cancelled. Reason: {{reason}}.',
     'Sent when an approved leave request is cancelled and the balance is refunded',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_APPROVED_CANCELLED', 'EMAIL', 'en', 'Approved leave cancelled',
     'Hello {{recipientName}}, approved leave request {{leaveRequestId}} for {{employeeName}} ({{startDate}} to {{endDate}}) was cancelled. Reason: {{reason}}.',
     'Email counterpart of LEAVE_APPROVED_CANCELLED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('DELEGATION_CREATED', 'IN_APP', 'en', 'Leave approval delegation created',
     '{{delegatorName}} delegated leave approval to {{delegateName}} from {{startDate}} to {{endDate}}.',
     'Sent when a leave approval delegation is created',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('DELEGATION_CREATED', 'EMAIL', 'en', 'Leave approval delegation created',
     'Hello {{recipientName}}, {{delegatorName}} delegated leave approval to {{delegateName}} from {{startDate}} to {{endDate}}.',
     'Email counterpart of DELEGATION_CREATED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('DELEGATION_REVOKED', 'IN_APP', 'en', 'Leave approval delegation revoked',
     '{{delegatorName}} revoked the leave approval delegation for {{delegateName}}.',
     'Sent when a leave approval delegation is revoked',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('DELEGATION_REVOKED', 'EMAIL', 'en', 'Leave approval delegation revoked',
     'Hello {{recipientName}}, {{delegatorName}} revoked the leave approval delegation for {{delegateName}}.',
     'Email counterpart of DELEGATION_REVOKED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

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
            'DELEGATION_REVOKED'
        )
    );
