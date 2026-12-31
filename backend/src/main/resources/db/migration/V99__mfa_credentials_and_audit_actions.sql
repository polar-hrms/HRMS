-- GAP-M1-01: optional TOTP multi-factor authentication with single-use
-- recovery codes, for tenant admins/HR and platform administrators.
-- Secrets are stored encrypted (tenant DEK for tenant users, master key for
-- platform users) and recovery codes are stored as SHA-256 hashes only.

CREATE TABLE polar_auth.auth_mfa_credentials (
    mfa_credential_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id         UUID,
    owner_type        VARCHAR(20)  NOT NULL,
    owner_id          UUID         NOT NULL,
    secret_encrypted  TEXT         NOT NULL,
    confirmed_at      TIMESTAMPTZ,
    last_used_step    BIGINT,
    status            SMALLINT     NOT NULL DEFAULT 1,
    is_active         BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by        UUID         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        UUID         NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by        UUID,
    deleted_at        TIMESTAMPTZ,
    row_version       BIGINT       NOT NULL DEFAULT 1,
    remarks           TEXT,
    CONSTRAINT pk_auth_mfa_credentials PRIMARY KEY (mfa_credential_id),
    CONSTRAINT ck_auth_mfa_credentials_owner_type CHECK (
        owner_type IN ('TENANT_USER', 'PLATFORM_USER')
    ),
    CONSTRAINT ck_auth_mfa_credentials_tenant_scope CHECK (
        (owner_type = 'TENANT_USER' AND tenant_id IS NOT NULL)
        OR (owner_type = 'PLATFORM_USER' AND tenant_id IS NULL)
    ),
    CONSTRAINT ck_auth_mfa_credentials_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_auth_mfa_credentials_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_auth_mfa_credentials_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_auth_mfa_credentials_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_auth_mfa_credentials_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

CREATE UNIQUE INDEX ux_auth_mfa_credentials_owner
    ON polar_auth.auth_mfa_credentials (owner_type, owner_id)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_auth.auth_mfa_recovery_codes (
    recovery_code_id  UUID         NOT NULL DEFAULT gen_random_uuid(),
    mfa_credential_id UUID         NOT NULL,
    tenant_id         UUID,
    code_hash         VARCHAR(200) NOT NULL,
    used_at           TIMESTAMPTZ,
    status            SMALLINT     NOT NULL DEFAULT 1,
    is_active         BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by        UUID         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        UUID         NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by        UUID,
    deleted_at        TIMESTAMPTZ,
    row_version       BIGINT       NOT NULL DEFAULT 1,
    remarks           TEXT,
    CONSTRAINT pk_auth_mfa_recovery_codes PRIMARY KEY (recovery_code_id),
    CONSTRAINT ck_auth_mfa_recovery_codes_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_auth_mfa_recovery_codes_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_auth_mfa_recovery_codes_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_auth_mfa_recovery_codes_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_auth_mfa_recovery_codes_credential FOREIGN KEY (mfa_credential_id)
        REFERENCES polar_auth.auth_mfa_credentials (mfa_credential_id),
    CONSTRAINT fk_auth_mfa_recovery_codes_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

CREATE INDEX ix_auth_mfa_recovery_codes_credential
    ON polar_auth.auth_mfa_recovery_codes (mfa_credential_id);
CREATE UNIQUE INDEX ux_auth_mfa_recovery_codes_hash
    ON polar_auth.auth_mfa_recovery_codes (mfa_credential_id, code_hash)
    WHERE is_deleted = FALSE;

-- Row-Level Security: tenant rows require the tenant context; platform rows
-- require the transaction-local platform-admin flag (V27 pattern).
ALTER TABLE polar_auth.auth_mfa_credentials ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_auth.auth_mfa_credentials FORCE ROW LEVEL SECURITY;
CREATE POLICY auth_mfa_credentials_tenant_policy ON polar_auth.auth_mfa_credentials
    FOR ALL
    USING (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );
CREATE POLICY auth_mfa_credentials_platform_policy ON polar_auth.auth_mfa_credentials
    FOR ALL
    USING (
        tenant_id IS NULL
        AND current_setting('app.is_platform_admin', true) = 'true'
    )
    WITH CHECK (
        tenant_id IS NULL
        AND current_setting('app.is_platform_admin', true) = 'true'
    );

ALTER TABLE polar_auth.auth_mfa_recovery_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_auth.auth_mfa_recovery_codes FORCE ROW LEVEL SECURITY;
CREATE POLICY auth_mfa_recovery_codes_tenant_policy ON polar_auth.auth_mfa_recovery_codes
    FOR ALL
    USING (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );
CREATE POLICY auth_mfa_recovery_codes_platform_policy ON polar_auth.auth_mfa_recovery_codes
    FOR ALL
    USING (
        tenant_id IS NULL
        AND current_setting('app.is_platform_admin', true) = 'true'
    )
    WITH CHECK (
        tenant_id IS NULL
        AND current_setting('app.is_platform_admin', true) = 'true'
    );

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_auth.auth_mfa_credentials, polar_auth.auth_mfa_recovery_codes
    TO polar_runtime;

-- MFA_MANAGE allows a user to enrol/verify/disable their own second factor.
-- Platform administrators use their role instead of this permission.
INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
SELECT gen_random_uuid(),
       'MFA_MANAGE',
       'Manage own multi-factor authentication',
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
WHERE NOT EXISTS (
    SELECT 1 FROM polar_iam.iam_permissions
    WHERE code = 'MFA_MANAGE' AND is_deleted = FALSE
);

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p
  ON p.code = 'MFA_MANAGE'
 AND p.is_deleted = FALSE
 AND p.is_active = TRUE
 AND p.status = 1
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
  AND r.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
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
            'AUTH_MFA_RESET'
        )
    );
