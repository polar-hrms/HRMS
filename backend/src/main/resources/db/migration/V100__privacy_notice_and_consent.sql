-- GAP-M10-01: versioned privacy notice (platform default + tenant override)
-- and append-only consent/acceptance records.

CREATE SCHEMA IF NOT EXISTS polar_priv;

CREATE TABLE polar_priv.priv_privacy_notices (
    notice_id       UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID,
    version         VARCHAR(40)  NOT NULL,
    title           VARCHAR(200) NOT NULL,
    content         TEXT         NOT NULL,
    purpose_summary TEXT         NOT NULL,
    effective_from  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_by    UUID         NOT NULL,
    status          SMALLINT     NOT NULL DEFAULT 1,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by      UUID         NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by      UUID,
    deleted_at      TIMESTAMPTZ,
    row_version     BIGINT       NOT NULL DEFAULT 1,
    remarks         TEXT,
    CONSTRAINT pk_priv_privacy_notices PRIMARY KEY (notice_id),
    CONSTRAINT ck_priv_privacy_notices_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_priv_privacy_notices_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_priv_privacy_notices_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_priv_privacy_notices_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_priv_privacy_notices_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

CREATE UNIQUE INDEX ux_priv_privacy_notices_version
    ON polar_priv.priv_privacy_notices
    (COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid), version)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_priv.priv_consent_records (
    consent_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL,
    user_id        UUID         NOT NULL,
    employee_id    UUID,
    notice_id      UUID         NOT NULL,
    notice_version VARCHAR(40)  NOT NULL,
    purpose        VARCHAR(64)  NOT NULL,
    action         VARCHAR(20)  NOT NULL,
    ip_address     VARCHAR(45),
    user_agent     VARCHAR(500),
    recorded_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status         SMALLINT     NOT NULL DEFAULT 1,
    is_active      BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by     UUID         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by     UUID         NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by     UUID,
    deleted_at     TIMESTAMPTZ,
    row_version    BIGINT       NOT NULL DEFAULT 1,
    remarks        TEXT,
    CONSTRAINT pk_priv_consent_records PRIMARY KEY (consent_id),
    CONSTRAINT ck_priv_consent_records_action CHECK (action IN ('ACCEPTED', 'WITHDRAWN')),
    CONSTRAINT ck_priv_consent_records_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_priv_consent_records_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_priv_consent_records_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_priv_consent_records_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_priv_consent_records_user FOREIGN KEY (tenant_id, user_id)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT fk_priv_consent_records_notice FOREIGN KEY (notice_id)
        REFERENCES polar_priv.priv_privacy_notices (notice_id)
);

CREATE INDEX ix_priv_consent_records_user
    ON polar_priv.priv_consent_records (tenant_id, user_id, recorded_at DESC);

CREATE OR REPLACE FUNCTION polar_priv.fn_consent_records_append_only()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'privacy consent records are append-only';
END;
$$;

CREATE TRIGGER trg_priv_consent_records_append_only
    BEFORE UPDATE OR DELETE ON polar_priv.priv_consent_records
    FOR EACH ROW
    EXECUTE FUNCTION polar_priv.fn_consent_records_append_only();

ALTER TABLE polar_priv.priv_privacy_notices ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_priv.priv_privacy_notices FORCE ROW LEVEL SECURITY;
CREATE POLICY priv_privacy_notices_read_policy ON polar_priv.priv_privacy_notices
    FOR SELECT
    USING (
        tenant_id IS NULL
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );
CREATE POLICY priv_privacy_notices_tenant_write_policy ON polar_priv.priv_privacy_notices
    FOR ALL
    USING (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );
CREATE POLICY priv_privacy_notices_platform_write_policy ON polar_priv.priv_privacy_notices
    FOR ALL
    USING (
        tenant_id IS NULL
        AND current_setting('app.is_platform_admin', true) = 'true'
    )
    WITH CHECK (
        tenant_id IS NULL
        AND current_setting('app.is_platform_admin', true) = 'true'
    );

ALTER TABLE polar_priv.priv_consent_records ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_priv.priv_consent_records FORCE ROW LEVEL SECURITY;
CREATE POLICY priv_consent_records_tenant_policy ON polar_priv.priv_consent_records
    FOR ALL
    USING (
        tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

GRANT USAGE ON SCHEMA polar_priv TO polar_runtime;
GRANT SELECT, INSERT ON polar_priv.priv_privacy_notices TO polar_runtime;
GRANT SELECT, INSERT ON polar_priv.priv_consent_records TO polar_runtime;
GRANT EXECUTE ON FUNCTION polar_priv.fn_consent_records_append_only() TO polar_runtime;

-- Placeholder platform default notice (owner decision 4: non-blocking).
INSERT INTO polar_priv.priv_privacy_notices
    (tenant_id, version, title, content, purpose_summary, published_by, created_by, updated_by)
SELECT NULL,
       '2026-01',
       'Polar HRMS Privacy Notice',
       'Polar HRMS processes employee personal data to administer employment, attendance, leave, shifts and statutory records. This placeholder notice is shown for consent capture and will be replaced by the tenant legal notice. Contact your HR administrator to exercise access, correction, withdrawal or erasure rights.',
       'CORE_HR: identity, contact, employment, attendance and leave records for HR administration. OPTIONAL_SENSITIVE_DATA: bank and statutory identifiers for payroll and legal compliance.',
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
WHERE NOT EXISTS (
    SELECT 1 FROM polar_priv.priv_privacy_notices
    WHERE tenant_id IS NULL AND version = '2026-01'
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
            'PRIVACY_NOTICE_PUBLISHED'
        )
    );
