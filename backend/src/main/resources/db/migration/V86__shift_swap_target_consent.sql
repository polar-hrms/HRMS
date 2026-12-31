-- V86__shift_swap_target_consent.sql
-- WF-SHIFT-001: require the target employee's consent before a shift swap can
-- be reviewed.
--   1. shift_swap_requests gains consent columns and the AWAITING_TARGET_CONSENT
--      and DECLINED states.
--   2. Append-only shift_swap_consent_history records each consent decision.
--   3. Notification templates for the consent step.
--   4. Audit action SHIFT_SWAP_CONSENT_RECORDED added to the whitelist.

ALTER TABLE polar_shift.shift_swap_requests
    DROP CONSTRAINT ck_shift_swap_requests_request_status,
    DROP CONSTRAINT ck_shift_swap_requests_review;

-- AWAITING_TARGET_CONSENT is 22 characters; widen the status column first.
ALTER TABLE polar_shift.shift_swap_requests
    ALTER COLUMN request_status TYPE VARCHAR(30);

ALTER TABLE polar_shift.shift_swap_requests
    ADD COLUMN consent_status       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN consent_recorded_by  UUID,
    ADD COLUMN consent_recorded_at  TIMESTAMPTZ,
    ADD COLUMN consent_remarks      TEXT;

-- Rows that already finished before V86 stay readable as consent-recorded.
UPDATE polar_shift.shift_swap_requests
   SET consent_status = 'ACCEPTED',
       consent_recorded_by = COALESCE(reviewed_by, updated_by),
       consent_recorded_at = COALESCE(reviewed_at, updated_at),
       consent_remarks = 'Backfilled: request completed before target consent existed'
 WHERE request_status IN ('APPROVED', 'REJECTED', 'CANCELLED');

-- Requests still open at upgrade time never had a consent step; they enter the
-- new flow at the consent stage instead of violating the consent-state CHECK.
UPDATE polar_shift.shift_swap_requests
   SET request_status = 'AWAITING_TARGET_CONSENT'
 WHERE request_status = 'PENDING';

ALTER TABLE polar_shift.shift_swap_requests
    ADD CONSTRAINT ck_shift_swap_requests_consent_status CHECK (
        consent_status IN ('PENDING', 'ACCEPTED', 'DECLINED')
    ),
    ADD CONSTRAINT ck_shift_swap_requests_consent_record CHECK (
        (consent_status = 'PENDING'
            AND consent_recorded_by IS NULL AND consent_recorded_at IS NULL)
        OR
        (consent_status IN ('ACCEPTED', 'DECLINED')
            AND consent_recorded_by IS NOT NULL AND consent_recorded_at IS NOT NULL)
    ),
    ADD CONSTRAINT ck_shift_swap_requests_request_status CHECK (
        request_status IN (
            'AWAITING_TARGET_CONSENT', 'PENDING', 'APPROVED',
            'REJECTED', 'DECLINED', 'CANCELLED'
        )
    ),
    ADD CONSTRAINT ck_shift_swap_requests_review CHECK (
        (request_status IN ('AWAITING_TARGET_CONSENT', 'PENDING')
            AND reviewed_by IS NULL AND reviewed_at IS NULL)
        OR
        (request_status IN ('APPROVED', 'REJECTED')
            AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
        OR
        (request_status IN ('CANCELLED', 'DECLINED'))
    ),
    ADD CONSTRAINT ck_shift_swap_requests_consent_state CHECK (
        (request_status = 'AWAITING_TARGET_CONSENT' AND consent_status = 'PENDING')
        OR (request_status = 'PENDING' AND consent_status = 'ACCEPTED')
        OR (request_status = 'DECLINED' AND consent_status = 'DECLINED')
        OR (request_status = 'CANCELLED'
            AND consent_status IN ('PENDING', 'ACCEPTED'))
        OR (request_status IN ('APPROVED', 'REJECTED')
            AND consent_status = 'ACCEPTED')
    ),
    ADD CONSTRAINT uq_shift_swap_requests_tenant_swap
        UNIQUE (tenant_id, swap_request_id);

DROP INDEX polar_shift.uq_shift_swap_requests_pending_pair;

CREATE UNIQUE INDEX uq_shift_swap_requests_pending_pair
    ON polar_shift.shift_swap_requests
        (tenant_id, requester_id, target_employee_id, swap_date)
    WHERE is_deleted = FALSE
      AND request_status IN ('AWAITING_TARGET_CONSENT', 'PENDING');

CREATE TABLE polar_shift.shift_swap_consent_history (
    consent_event_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID        NOT NULL,
    swap_request_id  UUID        NOT NULL,
    decision         VARCHAR(20) NOT NULL,
    remarks          TEXT,
    recorded_by      UUID        NOT NULL,
    recorded_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by       UUID        NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_shift_swap_consent_history PRIMARY KEY (consent_event_id),
    CONSTRAINT ck_shift_swap_consent_history_decision CHECK (
        decision IN ('ACCEPTED', 'DECLINED')
    ),
    CONSTRAINT fk_shift_swap_consent_history_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_shift_swap_consent_history_swap
        FOREIGN KEY (tenant_id, swap_request_id)
        REFERENCES polar_shift.shift_swap_requests (tenant_id, swap_request_id)
);

CREATE INDEX ix_shift_swap_consent_history_swap
    ON polar_shift.shift_swap_consent_history
        (tenant_id, swap_request_id, recorded_at);

ALTER TABLE polar_shift.shift_swap_consent_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_shift.shift_swap_consent_history FORCE ROW LEVEL SECURITY;
CREATE POLICY shift_swap_consent_history_tenant_policy
    ON polar_shift.shift_swap_consent_history
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

CREATE OR REPLACE FUNCTION polar_shift.fn_shift_swap_consent_history_append_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'shift_swap_consent_history is append-only';
END;
$$;

CREATE TRIGGER trg_shift_swap_consent_history_append_only
    BEFORE UPDATE OR DELETE ON polar_shift.shift_swap_consent_history
    FOR EACH ROW
    EXECUTE FUNCTION polar_shift.fn_shift_swap_consent_history_append_only();

GRANT SELECT, INSERT
    ON polar_shift.shift_swap_consent_history TO polar_runtime;

GRANT EXECUTE
    ON FUNCTION polar_shift.fn_shift_swap_consent_history_append_only()
    TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Notification templates for the consent step.
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_notification_templates
    (template_code, channel, locale, subject_template, body_template, description, created_by, updated_by)
VALUES
    ('SHIFT_SWAP_CONSENT_PENDING', 'IN_APP', 'en', 'Shift swap needs your consent',
     '{{employeeName}} requested a shift swap with you for {{swapDate}}. Accept or decline it.',
     'Sent to the target employee when a swap is requested',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SHIFT_SWAP_CONSENT_PENDING', 'EMAIL', 'en', 'Shift swap needs your consent',
     'Hello {{recipientName}}, {{employeeName}} requested a shift swap with you for {{swapDate}}. Sign in to accept or decline it.',
     'Email counterpart of SHIFT_SWAP_CONSENT_PENDING',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SHIFT_SWAP_CONSENT_RECORDED', 'IN_APP', 'en', 'Shift swap consent recorded',
     '{{employeeName}} recorded the swap target decision for {{swapDate}}: {{decision}}.',
     'Sent to the requester and reviewers when the target responds',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

-- ---------------------------------------------------------------------------
-- Audit action whitelist: V85 list plus SHIFT_SWAP_CONSENT_RECORDED.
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
            'SHIFT_SWAP_CONSENT_RECORDED',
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
