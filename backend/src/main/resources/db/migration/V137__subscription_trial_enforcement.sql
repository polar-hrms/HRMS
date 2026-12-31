-- V137__subscription_trial_enforcement.sql
-- Task 2: enforce the subscription after the free trial. Forward-only.

-- Reminder stage: 0 none, 1 seven days, 2 three days, 3 one day.
ALTER TABLE polar_tenant.tenant_subscriptions
    ADD COLUMN trial_reminder_stage SMALLINT NOT NULL DEFAULT 0;

ALTER TABLE polar_tenant.tenant_subscriptions
    ADD CONSTRAINT ck_tenant_subscriptions_reminder_stage
    CHECK (trial_reminder_stage BETWEEN 0 AND 3);

ALTER TABLE polar_tenant.tenant_subscriptions
    ADD COLUMN trial_expiry_recorded BOOLEAN NOT NULL DEFAULT FALSE;

-- Tenants whose trial had already ended when this release ships receive 14
-- days' notice from the current date in IST (Asia/Kolkata).
UPDATE polar_tenant.tenant_subscriptions
SET current_period_start = (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date,
    current_period_end = (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date + 14,
    trial_ends_at = (((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date + 14)::timestamp
                      AT TIME ZONE 'Asia/Kolkata'),
    trial_reminder_stage = 0,
    updated_at = CURRENT_TIMESTAMP,
    row_version = row_version + 1
WHERE is_deleted = FALSE
  AND subscription_status = 'TRIAL'
  AND (trial_ends_at IS NULL OR trial_ends_at <= CURRENT_TIMESTAMP);

-- The demo tenant is a permanent ACTIVE tenant, not a trial tenant.
UPDATE polar_tenant.tenant_subscriptions ts
SET plan_id = (SELECT plan_id FROM polar_sys.sys_subscription_plans
                WHERE code = 'FREE' AND is_deleted = FALSE LIMIT 1),
    subscription_status = 'ACTIVE',
    current_period_start = (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date,
    current_period_end = (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date + 30,
    trial_ends_at = NULL,
    trial_reminder_stage = 0,
    updated_at = CURRENT_TIMESTAMP,
    row_version = ts.row_version + 1
FROM polar_tenant.tenant_tenants t
WHERE ts.tenant_id = t.tenant_id
  AND lower(t.slug) = 'polar-demo'
  AND ts.is_deleted = FALSE;

INSERT INTO polar_tenant.tenant_subscriptions
    (tenant_id, plan_id, subscription_status, current_period_start,
     current_period_end, trial_ends_at, trial_reminder_stage,
     created_by, updated_by)
SELECT t.tenant_id,
       p.plan_id,
       'ACTIVE',
       (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date,
       (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date + 30,
       NULL,
       0,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_tenant.tenant_tenants t
JOIN polar_sys.sys_subscription_plans p
  ON p.code = 'FREE' AND p.is_deleted = FALSE
WHERE lower(t.slug) = 'polar-demo'
  AND NOT EXISTS (
      SELECT 1 FROM polar_tenant.tenant_subscriptions ts
      WHERE ts.tenant_id = t.tenant_id
        AND ts.is_deleted = FALSE
        AND ts.subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE')
  );

-- Tenant plan subscription requests sent to the platform team.
CREATE TABLE polar_tenant.tenant_subscription_requests (
    request_id       UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    plan_id          UUID         NOT NULL,
    request_status   VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    note             VARCHAR(500),
    decision_note    VARCHAR(500),
    decided_by       UUID,
    decided_at       TIMESTAMPTZ,
    subscription_id  UUID,
    status           SMALLINT     NOT NULL DEFAULT 1,
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by       UUID         NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by       UUID         NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by       UUID,
    deleted_at       TIMESTAMPTZ,
    row_version      BIGINT       NOT NULL DEFAULT 1,
    remarks          TEXT,
    CONSTRAINT pk_tenant_subscription_requests PRIMARY KEY (request_id),
    CONSTRAINT fk_tenant_subscription_requests_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_tenant_subscription_requests_plan FOREIGN KEY (plan_id)
        REFERENCES polar_sys.sys_subscription_plans (plan_id),
    CONSTRAINT ck_tenant_subscription_requests_status CHECK (
        request_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')
    ),
    CONSTRAINT ck_tenant_subscription_requests_lifecycle CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_tenant_subscription_requests_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_tenant_subscription_requests_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_tenant_subscription_requests_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_tenant_subscription_requests_pending
    ON polar_tenant.tenant_subscription_requests (tenant_id)
    WHERE request_status = 'PENDING' AND is_deleted = FALSE;
CREATE INDEX ix_tenant_subscription_requests_tenant
    ON polar_tenant.tenant_subscription_requests (tenant_id, created_at DESC);

ALTER TABLE polar_tenant.tenant_subscription_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_tenant.tenant_subscription_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_subscription_requests_platform_policy
    ON polar_tenant.tenant_subscription_requests
    FOR ALL
    USING (current_setting('app.is_platform_admin', true) = 'true')
    WITH CHECK (current_setting('app.is_platform_admin', true) = 'true');
CREATE POLICY tenant_subscription_requests_tenant_policy
    ON polar_tenant.tenant_subscription_requests
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_tenant.tenant_subscription_requests TO polar_runtime;

-- Scheduled job: trial reminder. Rebuild the job-name CHECK as a superset.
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
            'LEAVE_ESCALATION_SCAN',
            'REPORT_SCHEDULE_RUN',
            'OFFBOARDING_GRACE_EXPIRY',
            'SUBSCRIPTION_TRIAL_REMINDER'
        )
    );

-- Task 2 audit actions. Rebuild the action CHECK as a strict superset of V136.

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
            'EMPLOYEE_CHANGE_REQUEST_CANCELLED',
            'LETTER_TEMPLATE_CREATED',
            'LETTER_TEMPLATE_UPDATED',
            'LETTER_TEMPLATE_DELETED',
            'LETTER_GENERATED',
            'LETTER_SENT',
            'LETTER_ACKNOWLEDGED',
            'NOTIFICATION_PREFERENCES_UPDATED',
            'AUTH_SESSION_REVOKED',
            'ROLE_CREATED',
            'ROLE_UPDATED',
            'ROLE_PERMISSIONS_UPDATED',
            'USER_ROLE_CHANGED',
            'ORG_PROFILE_LOGO_UPDATED',
            'EMPLOYEE_PHOTO_UPDATED',
            'OPTIONAL_HOLIDAY_SELECTED',
            'OPTIONAL_HOLIDAY_DESELECTED',
            'COMP_OFF_ADJUSTED',
            'REPORT_SCHEDULE_CREATED',
            'REPORT_SCHEDULE_UPDATED',
            'REPORT_SCHEDULE_DELETED',
            'REPORT_SCHEDULE_RUN',
            'PLATFORM_MASTER_CREATED',
            'PLATFORM_MASTER_UPDATED',
            'PLATFORM_MASTER_DEACTIVATED',
            'PLATFORM_MASTER_IMPORTED',
            'AUTH_STEP_UP_SUCCESS',
            'AUTH_STEP_UP_FAILED',
            'AUTH_REFRESH_REUSED',
            'PLATFORM_OPERATOR_INVITED',
            'PLATFORM_OPERATOR_UPDATED',
            'PLATFORM_OPERATOR_DISABLED',
            'PLATFORM_OPERATOR_ENABLED',
            'PLATFORM_OPERATOR_PASSWORD_RESET',
            'PLATFORM_OPERATOR_UNLOCKED',
            'PLATFORM_SETTINGS_UPDATED',
            'PLATFORM_ANNOUNCEMENT_CREATED',
            'PLATFORM_ANNOUNCEMENT_SENT',
            'PLATFORM_ANNOUNCEMENT_SCHEDULED',
            'PLATFORM_CONTACT_LOGGED',
            'SUPPORT_REQUEST_CREATED',
            'SUPPORT_REQUEST_UPDATED',
            'COMPLIANCE_CLOCK_UPDATED',
            'PLATFORM_BREACH_CONFIG_UPDATED',
            'BREACH_EVIDENCE_EXPORTED',
            'PLATFORM_MFA_OPTIONAL',
            'SUBSCRIPTION_REQUESTED',
            'SUBSCRIPTION_REQUEST_APPROVED',
            'SUBSCRIPTION_REQUEST_REJECTED',
            'SUBSCRIPTION_REQUEST_CANCELLED',
            'SUBSCRIPTION_ACTIVATED',
            'SUBSCRIPTION_TRIAL_EXPIRED',
            'SUBSCRIPTION_TRIAL_REMINDER_SENT'
        )
    );
