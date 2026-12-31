-- GAP-M6-10: labour-code configuration masters and entity criteria.
-- GAP-M6-01: leave policy applicable employee category / establishment / state.

CREATE TABLE polar_org.org_employee_categories (
    employee_category_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id            UUID         NOT NULL,
    category_code        VARCHAR(40)  NOT NULL,
    category_name        VARCHAR(150) NOT NULL,
    description          TEXT,
    is_default           BOOLEAN      NOT NULL DEFAULT FALSE,
    status               SMALLINT     NOT NULL DEFAULT 1,
    is_active            BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted           BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by           UUID         NOT NULL,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by           UUID         NOT NULL,
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by           UUID,
    deleted_at           TIMESTAMPTZ,
    row_version          BIGINT       NOT NULL DEFAULT 1,
    remarks              TEXT,
    CONSTRAINT pk_org_employee_categories PRIMARY KEY (employee_category_id),
    CONSTRAINT ck_org_employee_categories_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_employee_categories_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_employee_categories_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_org_employee_categories_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_employee_categories_tenant_cat UNIQUE (tenant_id, employee_category_id)
);

CREATE UNIQUE INDEX uq_org_employee_categories_tenant_code
    ON polar_org.org_employee_categories (tenant_id, category_code)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_org.org_establishment_types (
    establishment_type_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id             UUID         NOT NULL,
    type_code             VARCHAR(40)  NOT NULL,
    type_name             VARCHAR(150) NOT NULL,
    description           TEXT,
    status                SMALLINT     NOT NULL DEFAULT 1,
    is_active             BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted            BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by            UUID         NOT NULL,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by            UUID         NOT NULL,
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by            UUID,
    deleted_at            TIMESTAMPTZ,
    row_version           BIGINT       NOT NULL DEFAULT 1,
    remarks               TEXT,
    CONSTRAINT pk_org_establishment_types PRIMARY KEY (establishment_type_id),
    CONSTRAINT ck_org_establishment_types_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_establishment_types_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_establishment_types_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_org_establishment_types_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_establishment_types_tenant_type UNIQUE (tenant_id, establishment_type_id)
);

CREATE UNIQUE INDEX uq_org_establishment_types_tenant_code
    ON polar_org.org_establishment_types (tenant_id, type_code)
    WHERE is_deleted = FALSE;

ALTER TABLE polar_org.org_employee_categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_employee_categories FORCE ROW LEVEL SECURITY;
CREATE POLICY org_employee_categories_tenant_policy ON polar_org.org_employee_categories
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_establishment_types ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_establishment_types FORCE ROW LEVEL SECURITY;
CREATE POLICY org_establishment_types_tenant_policy ON polar_org.org_establishment_types
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE ON polar_org.org_employee_categories TO polar_runtime;
GRANT SELECT, INSERT, UPDATE ON polar_org.org_establishment_types TO polar_runtime;

INSERT INTO polar_org.org_employee_categories
    (employee_category_id, tenant_id, category_code, category_name, description,
     is_default, created_by, updated_by)
SELECT gen_random_uuid(), t.tenant_id, d.code, d.name, d.description, d.is_default,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_tenant.tenant_tenants t
CROSS JOIN (VALUES
    ('PERMANENT', 'Permanent', 'Regular permanent employee', TRUE),
    ('PROBATION', 'Probation', 'Employee on probation', FALSE),
    ('CONTRACT', 'Contract', 'Fixed-term or contract employee', FALSE)
) AS d(code, name, description, is_default)
WHERE t.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_org.org_employee_categories c
      WHERE c.tenant_id = t.tenant_id AND c.category_code = d.code
  );

INSERT INTO polar_org.org_establishment_types
    (establishment_type_id, tenant_id, type_code, type_name, description,
     created_by, updated_by)
SELECT gen_random_uuid(), t.tenant_id, d.code, d.name, d.description,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_tenant.tenant_tenants t
CROSS JOIN (VALUES
    ('FACTORY', 'Factory', 'Factory / manufacturing establishment'),
    ('SHOP', 'Shop', 'Shop or commercial establishment'),
    ('OFFICE', 'Office', 'Office establishment')
) AS d(code, name, description)
WHERE t.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_org.org_establishment_types e
      WHERE e.tenant_id = t.tenant_id AND e.type_code = d.code
  );

ALTER TABLE polar_org.org_branches
    ADD COLUMN establishment_type_id UUID,
    ADD COLUMN working_conditions VARCHAR(500),
    ADD COLUMN exemption_flags VARCHAR(500),
    ADD CONSTRAINT fk_org_branches_establishment_type
        FOREIGN KEY (tenant_id, establishment_type_id)
        REFERENCES polar_org.org_establishment_types (tenant_id, establishment_type_id);

ALTER TABLE polar_emp.emp_employees
    ADD COLUMN employee_category_id UUID,
    ADD CONSTRAINT fk_emp_employees_employee_category
        FOREIGN KEY (tenant_id, employee_category_id)
        REFERENCES polar_org.org_employee_categories (tenant_id, employee_category_id);

CREATE INDEX ix_emp_employees_employee_category
    ON polar_emp.emp_employees (tenant_id, employee_category_id);

ALTER TABLE polar_lev.lev_leave_policies
    ADD COLUMN applicable_employee_category_id UUID,
    ADD COLUMN applicable_establishment_type_id UUID,
    ADD COLUMN applicable_state VARCHAR(100),
    ADD CONSTRAINT fk_lev_leave_policies_employee_category
        FOREIGN KEY (tenant_id, applicable_employee_category_id)
        REFERENCES polar_org.org_employee_categories (tenant_id, employee_category_id),
    ADD CONSTRAINT fk_lev_leave_policies_establishment_type
        FOREIGN KEY (tenant_id, applicable_establishment_type_id)
        REFERENCES polar_org.org_establishment_types (tenant_id, establishment_type_id);

DROP INDEX polar_lev.uq_lev_leave_policies_tenant_type_location_active;

CREATE UNIQUE INDEX uq_lev_leave_policies_scope_active
    ON polar_lev.lev_leave_policies
        (tenant_id, leave_type_id, applicable_work_location_id,
         applicable_employee_category_id, applicable_establishment_type_id,
         applicable_state, effective_from)
    NULLS NOT DISTINCT
    WHERE is_deleted = FALSE AND is_active = TRUE;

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
            'BREACH_DEADLINE_REMINDER_SENT',
            'EMPLOYEE_CATEGORY_CREATED',
            'EMPLOYEE_CATEGORY_UPDATED',
            'ESTABLISHMENT_TYPE_CREATED',
            'ESTABLISHMENT_TYPE_UPDATED'
        )
    );
