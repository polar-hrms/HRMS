-- GAP-M10-05: personal-data breach register with tenant and platform scope.

CREATE TABLE polar_priv.priv_breach_incidents (
    incident_id                UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                  UUID,
    reference_number           VARCHAR(40)  NOT NULL,
    title                      VARCHAR(255) NOT NULL,
    description                TEXT         NOT NULL,
    category                   VARCHAR(30)  NOT NULL,
    severity                   VARCHAR(20)  NOT NULL,
    status                     VARCHAR(20)  NOT NULL DEFAULT 'DETECTED',
    detected_at                TIMESTAMPTZ  NOT NULL,
    assessed_at                TIMESTAMPTZ,
    contained_at               TIMESTAMPTZ,
    notified_board_at          TIMESTAMPTZ,
    notified_affected_at       TIMESTAMPTZ,
    closed_at                  TIMESTAMPTZ,
    board_notification_deadline TIMESTAMPTZ NOT NULL,
    detailed_report_deadline   TIMESTAMPTZ  NOT NULL,
    last_reminder_sent_at      TIMESTAMPTZ,
    root_cause                 TEXT,
    remediation                TEXT,
    status_small               SMALLINT     NOT NULL DEFAULT 1,
    is_active                  BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                 BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                 UUID         NOT NULL,
    created_at                 TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                 UUID         NOT NULL,
    updated_at                 TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                 UUID,
    deleted_at                 TIMESTAMPTZ,
    row_version                BIGINT       NOT NULL DEFAULT 1,
    remarks                    TEXT,
    CONSTRAINT pk_priv_breach_incidents PRIMARY KEY (incident_id),
    CONSTRAINT uq_priv_breach_incidents_reference UNIQUE (reference_number),
    CONSTRAINT ck_priv_breach_incidents_category CHECK (
        category IN ('CONFIDENTIALITY', 'INTEGRITY', 'AVAILABILITY')
    ),
    CONSTRAINT ck_priv_breach_incidents_severity CHECK (
        severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')
    ),
    CONSTRAINT ck_priv_breach_incidents_status CHECK (
        status IN ('DETECTED', 'ASSESSED', 'CONTAINED', 'NOTIFIED', 'CLOSED')
    ),
    CONSTRAINT ck_priv_breach_incidents_status_small CHECK (status_small IN (0, 1, 2)),
    CONSTRAINT ck_priv_breach_incidents_active CHECK (
        is_active = (status_small = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_priv_breach_incidents_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_priv_breach_incidents_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

CREATE INDEX ix_priv_breach_incidents_tenant
    ON polar_priv.priv_breach_incidents (tenant_id, detected_at DESC);
CREATE INDEX ix_priv_breach_incidents_status
    ON polar_priv.priv_breach_incidents (status, board_notification_deadline);

ALTER TABLE polar_priv.priv_breach_incidents ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_priv.priv_breach_incidents FORCE ROW LEVEL SECURITY;
CREATE POLICY priv_breach_incidents_scope_policy ON polar_priv.priv_breach_incidents
    FOR ALL
    USING (
        tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
        OR current_setting('app.is_platform_admin', true) = 'true'
    )
    WITH CHECK (
        tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
        OR current_setting('app.is_platform_admin', true) = 'true'
    );

GRANT SELECT, INSERT, UPDATE ON polar_priv.priv_breach_incidents TO polar_runtime;

INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
SELECT '00000000-0000-0000-0000-000000000291'::UUID,
       'BREACH_REGISTER_MANAGE',
       'Record, update, notify and close personal-data breach incidents',
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
WHERE NOT EXISTS (
    SELECT 1 FROM polar_iam.iam_permissions
    WHERE code = 'BREACH_REGISTER_MANAGE' AND is_deleted = FALSE
);

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
CROSS JOIN polar_iam.iam_permissions p
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
  AND p.code = 'BREACH_REGISTER_MANAGE'
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );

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
            'NOTIFICATION_RETRY'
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
            'AUTH_MFA_ENROLLED',
            'AUTH_MFA_VERIFIED',
            'AUTH_MFA_DISABLED',
            'AUTH_MFA_RESET',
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
            'BREACH_DEADLINE_REMINDER_SENT'
        )
    );
