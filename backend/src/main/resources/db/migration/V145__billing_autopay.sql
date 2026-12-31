-- V145__billing_autopay.sql
-- G-11: optional monthly auto-pay with Razorpay token-based recurring payments.
-- Additive only: mandate consent, token state, debit schedule with a 24-hour
-- notice invariant, feature flag default off, RLS and audit actions.
-- Razorpay TEST keys only in this release; live keys are refused for auto-pay.

INSERT INTO polar_sys.sys_app_settings
    (setting_key, setting_value, description, created_by, updated_by)
VALUES
    ('billing.autopay_enabled', 'false'::jsonb, 'Feature flag for automatic monthly renewal (auto-pay). Default off.', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT (setting_key) WHERE is_deleted = FALSE DO NOTHING;

ALTER TABLE polar_billing.billing_orders DROP CONSTRAINT ck_billing_orders_kind;
ALTER TABLE polar_billing.billing_orders
    ADD CONSTRAINT ck_billing_orders_kind CHECK (
        order_kind IN ('NEW', 'RENEWAL', 'UPGRADE', 'OFFLINE', 'DOWNGRADE', 'COMP', 'CYCLE_CHANGE', 'AUTOPAY')
    );

CREATE TABLE polar_billing.billing_mandates (
    mandate_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    gateway VARCHAR(20) NOT NULL DEFAULT 'RAZORPAY',
    gateway_customer_id VARCHAR(120),
    gateway_token_id VARCHAR(120),
    method VARCHAR(10) NOT NULL,
    mandate_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    max_amount_paise BIGINT NOT NULL,
    frequency VARCHAR(20) NOT NULL DEFAULT 'MONTHLY',
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    plan_id UUID NOT NULL,
    plan_code VARCHAR(40) NOT NULL,
    plan_name VARCHAR(120) NOT NULL,
    billing_cycle VARCHAR(10) NOT NULL DEFAULT 'MONTHLY',
    consent_given BOOLEAN NOT NULL DEFAULT FALSE,
    consent_text VARCHAR(1000) NOT NULL,
    consented_by UUID NOT NULL,
    consented_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    gateway_auth_order_id VARCHAR(120),
    gateway_auth_payment_id VARCHAR(120),
    expires_at TIMESTAMPTZ,
    status_changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    cancelled_at TIMESTAMPTZ,
    cancel_reason VARCHAR(300),
    last_gateway_sync_at TIMESTAMPTZ,
    test_mode BOOLEAN NOT NULL DEFAULT TRUE,
    book_mode VARCHAR(12) NOT NULL DEFAULT 'DEMO',
    status SMALLINT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by UUID,
    deleted_at TIMESTAMPTZ,
    row_version BIGINT NOT NULL DEFAULT 1,
    remarks TEXT,
    CONSTRAINT fk_billing_mandates_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_billing_mandates_plan FOREIGN KEY (plan_id)
        REFERENCES polar_sys.sys_subscription_plans (plan_id),
    CONSTRAINT ck_billing_mandates_gateway CHECK (gateway IN ('RAZORPAY')),
    CONSTRAINT ck_billing_mandates_method CHECK (method IN ('CARD', 'UPI')),
    CONSTRAINT ck_billing_mandates_status CHECK (
        mandate_status IN ('PENDING', 'CONFIRMED', 'REJECTED', 'PAUSED', 'CANCELLED', 'EXPIRED')
    ),
    CONSTRAINT ck_billing_mandates_frequency CHECK (frequency = 'MONTHLY'),
    CONSTRAINT ck_billing_mandates_cycle CHECK (billing_cycle = 'MONTHLY'),
    CONSTRAINT ck_billing_mandates_max CHECK (max_amount_paise BETWEEN 100 AND 1500000),
    CONSTRAINT ck_billing_mandates_book CHECK (book_mode IN ('DEMO', 'LIVE', 'UNCLASSIFIED')),
    CONSTRAINT ck_billing_mandates_consent CHECK (consent_given = TRUE),
    CONSTRAINT ck_billing_mandates_lifecycle CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_billing_mandates_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_billing_mandates_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_billing_mandates_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_billing_mandates_active
    ON polar_billing.billing_mandates (tenant_id)
    WHERE is_deleted = FALSE AND mandate_status IN ('PENDING', 'CONFIRMED', 'PAUSED');
CREATE UNIQUE INDEX uq_billing_mandates_token
    ON polar_billing.billing_mandates (gateway, gateway_token_id)
    WHERE gateway_token_id IS NOT NULL AND is_deleted = FALSE;
CREATE INDEX ix_billing_mandates_tenant
    ON polar_billing.billing_mandates (tenant_id, created_at DESC);

CREATE TABLE polar_billing.billing_autopay_debits (
    debit_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    mandate_id UUID NOT NULL,
    order_id UUID,
    plan_code VARCHAR(40) NOT NULL,
    plan_name VARCHAR(120) NOT NULL,
    billing_cycle VARCHAR(10) NOT NULL DEFAULT 'MONTHLY',
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    amount_paise BIGINT NOT NULL,
    debit_status VARCHAR(24) NOT NULL DEFAULT 'NOTICE_SENT',
    notice_sent_at TIMESTAMPTZ NOT NULL,
    charge_not_before TIMESTAMPTZ NOT NULL,
    notice_count INTEGER NOT NULL DEFAULT 1,
    gateway_order_id VARCHAR(120),
    gateway_payment_id VARCHAR(120),
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(500),
    next_retry_at TIMESTAMPTZ,
    test_mode BOOLEAN NOT NULL DEFAULT TRUE,
    book_mode VARCHAR(12) NOT NULL DEFAULT 'DEMO',
    status SMALLINT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by UUID,
    deleted_at TIMESTAMPTZ,
    row_version BIGINT NOT NULL DEFAULT 1,
    remarks TEXT,
    CONSTRAINT fk_autopay_debits_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_autopay_debits_mandate FOREIGN KEY (mandate_id)
        REFERENCES polar_billing.billing_mandates (mandate_id),
    CONSTRAINT ck_autopay_debits_status CHECK (
        debit_status IN ('NOTICE_SENT', 'CHARGING', 'CAPTURED', 'FAILED', 'CANCELLED',
                         'SKIPPED', 'NEEDS_CONSENT', 'LATE_SUCCESS')
    ),
    CONSTRAINT ck_autopay_debits_cycle CHECK (billing_cycle = 'MONTHLY'),
    CONSTRAINT ck_autopay_debits_amount CHECK (amount_paise > 0 AND amount_paise <= 1500000),
    CONSTRAINT ck_autopay_debits_period CHECK (period_end > period_start),
    CONSTRAINT ck_autopay_debits_notice CHECK (
        charge_not_before >= notice_sent_at + INTERVAL '24 hours'
    ),
    CONSTRAINT ck_autopay_debits_attempts CHECK (attempt_count >= 0 AND notice_count >= 1),
    CONSTRAINT ck_autopay_debits_book CHECK (book_mode IN ('DEMO', 'LIVE', 'UNCLASSIFIED')),
    CONSTRAINT ck_autopay_debits_lifecycle CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_autopay_debits_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_autopay_debits_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_autopay_debits_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_autopay_debits_tenant_period
    ON polar_billing.billing_autopay_debits (tenant_id, period_start, period_end)
    WHERE is_deleted = FALSE AND debit_status NOT IN ('CANCELLED', 'SKIPPED');
CREATE UNIQUE INDEX uq_autopay_debits_order
    ON polar_billing.billing_autopay_debits (order_id)
    WHERE order_id IS NOT NULL AND is_deleted = FALSE;
CREATE INDEX ix_autopay_debits_tenant_status
    ON polar_billing.billing_autopay_debits (tenant_id, debit_status, created_at DESC);
CREATE INDEX ix_autopay_debits_due
    ON polar_billing.billing_autopay_debits (debit_status, charge_not_before);

ALTER TABLE polar_billing.billing_mandates ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_mandates FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_mandates_scope_policy ON polar_billing.billing_mandates
    FOR ALL
    USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_billing.billing_autopay_debits ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_autopay_debits FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_autopay_debits_scope_policy ON polar_billing.billing_autopay_debits
    FOR ALL
    USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

GRANT SELECT, INSERT, UPDATE, DELETE ON polar_billing.billing_mandates,
    polar_billing.billing_autopay_debits TO polar_runtime;

ALTER TABLE polar_audit.audit_events DROP CONSTRAINT ck_audit_events_action;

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
            'SUBSCRIPTION_TRIAL_REMINDER_SENT',
            'BILLING_PROFILE_UPDATED',
            'BILLING_ORDER_CREATED',
            'BILLING_PAYMENT_CAPTURED',
            'BILLING_PAYMENT_FAILED',
            'BILLING_WEBHOOK_PROCESSED',
            'BILLING_WEBHOOK_REJECTED',
            'BILLING_INVOICE_ISSUED',
            'BILLING_CREDIT_NOTE_ISSUED',
            'BILLING_REFUND_PROCESSED',
            'BILLING_OFFLINE_PAYMENT_RECORDED',
            'BILLING_RECONCILED',
            'BILLING_PLAN_DOWNGRADE_SCHEDULED',
            'BILLING_PLAN_DOWNGRADE_APPLIED',
            'SUBSCRIPTION_PAST_DUE',
            'SUBSCRIPTION_PAYMENT_REMINDER_SENT',
            'BILLING_COMP_GRANTED',
            'BILLING_ORDER_EXPIRED',
            'BILLING_ORDER_CANCELLED',
            'BILLING_ORDER_IDEMPOTENT_REPLAY',
            'BILLING_EVENT_RECORDED',
            'BILLING_EVENT_RETRIED',
            'BILLING_EVENT_DEAD',
            'BILLING_EVENT_REPLAYED',
            'BILLING_ALERT_RAISED',
            'BILLING_ALERT_ACKNOWLEDGED',
            'BILLING_LEDGER_POSTED',
            'BILLING_REVENUE_RECOGNIZED',
            'BILLING_PERIOD_CLOSED',
            'BILLING_WRITE_OFF',
            'BILLING_SETTLEMENT_IMPORTED',
            'BILLING_BACKFILL_REPORT',
            'BILLING_PRICE_CHANGED',
            'BILLING_INVOICE_EMAILED',
            'BILLING_CREDIT_NOTE_WINDOW_REJECTED',
            'BILLING_DUNNING_SENT',
            'SUBSCRIPTION_CANCELLED',
            'SUBSCRIPTION_CANCELLATION_SCHEDULED',
            'BILLING_REFUND_SYNCED',
            'BILLING_WEBHOOK_MODE_REJECTED',
            'BILLING_WEBHOOK_TOO_LARGE',
            'BILLING_PLAN_CYCLE_CHANGE_SCHEDULED',
            'BILLING_JOB_RUN',
            'BILLING_PRICE_CHANGE_NOTICE',
            'COMPLIANCE_REVIEW_SIGNED',
            'AUTOPAY_ENABLED',
            'AUTOPAY_CONSENT_RECORDED',
            'AUTOPAY_MANDATE_CONFIRMED',
            'AUTOPAY_MANDATE_REJECTED',
            'AUTOPAY_MANDATE_PAUSED',
            'AUTOPAY_MANDATE_CANCELLED',
            'AUTOPAY_MANDATE_EXPIRED',
            'AUTOPAY_CANCELLED_BY_TENANT',
            'AUTOPAY_NOTICE_SENT',
            'AUTOPAY_CHARGE_INITIATED',
            'AUTOPAY_CHARGE_CAPTURED',
            'AUTOPAY_CHARGE_FAILED',
            'AUTOPAY_RETRY_SCHEDULED',
            'AUTOPAY_LATE_SUCCESS',
            'AUTOPAY_REFUNDED_AFTER_REVIEW',
            'AUTOPAY_REVOKED_PLAN_CHANGE',
            'AUTOPAY_REVOKED_CANCELLATION',
            'AUTOPAY_REFUSED_LIVE_MODE',
            'AUTOPAY_NEEDS_NEW_CONSENT',
            'AUTOPAY_DEBIT_CANCELLED'
        )
    );
        )
    );

-- Re-assert the V144 job allowlist so V145 is the latest updater (no new job).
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
            'SUBSCRIPTION_TRIAL_REMINDER',
            'BILLING_RECONCILE'
        )
    );
