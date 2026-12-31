-- V56__create_att_overtime.sql
-- Phase 13 attendance overtime policies and calculated entries.
--
-- One active overtime policy per tenant. Entries are written by
-- OvertimeCalculationJob (daily) as PENDING and reviewed by HR. The unique
-- index on (tenant_id, employee_id, attendance_date) makes the job idempotent.

CREATE TABLE polar_att.att_overtime_policies (
    overtime_policy_id              UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                       UUID         NOT NULL,
    policy_name                     VARCHAR(150) NOT NULL,
    eligibility_employment_type_ids UUID[],
    daily_cap_minutes               INT          NOT NULL DEFAULT 180,
    weekly_cap_minutes              INT          NOT NULL DEFAULT 720,
    monthly_cap_minutes             INT          NOT NULL DEFAULT 2880,
    minimum_ot_minutes              INT          NOT NULL DEFAULT 30,
    weekday_multiplier              NUMERIC(4,2) NOT NULL DEFAULT 1.50,
    weekend_multiplier              NUMERIC(4,2) NOT NULL DEFAULT 2.00,
    holiday_multiplier              NUMERIC(4,2) NOT NULL DEFAULT 3.00,
    approval_required               BOOLEAN      NOT NULL DEFAULT TRUE,
    effective_from                  DATE         NOT NULL DEFAULT CURRENT_DATE,
    status                          SMALLINT     NOT NULL DEFAULT 1,
    is_active                       BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                      UUID         NOT NULL,
    created_at                      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                      UUID         NOT NULL,
    updated_at                      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                      UUID,
    deleted_at                      TIMESTAMPTZ,
    row_version                     BIGINT       NOT NULL DEFAULT 1,
    remarks                         TEXT,
    CONSTRAINT pk_att_overtime_policies PRIMARY KEY (overtime_policy_id),
    CONSTRAINT ck_att_overtime_policies_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_att_overtime_policies_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_att_overtime_policies_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_att_overtime_policies_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_att_overtime_policies_caps CHECK (
        daily_cap_minutes BETWEEN 1 AND 1440
        AND weekly_cap_minutes BETWEEN daily_cap_minutes AND 10080
        AND monthly_cap_minutes BETWEEN weekly_cap_minutes AND 44640
    ),
    CONSTRAINT ck_att_overtime_policies_minimum CHECK (
        minimum_ot_minutes BETWEEN 1 AND 1440
    ),
    CONSTRAINT ck_att_overtime_policies_multipliers CHECK (
        weekday_multiplier >= 1.00
        AND weekend_multiplier >= 1.00
        AND holiday_multiplier >= 1.00
    ),
    CONSTRAINT fk_att_overtime_policies_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_att_overtime_policies_tenant UNIQUE (tenant_id),
    CONSTRAINT uq_att_overtime_policies_tenant_policy
        UNIQUE (tenant_id, overtime_policy_id)
);

CREATE TABLE polar_att.att_overtime_entries (
    overtime_entry_id  UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id          UUID         NOT NULL,
    employee_id        UUID         NOT NULL,
    attendance_id      UUID,
    attendance_date    DATE         NOT NULL,
    overtime_policy_id UUID,
    ot_minutes         INT          NOT NULL,
    ot_type            VARCHAR(20)  NOT NULL,
    multiplier         NUMERIC(4,2) NOT NULL DEFAULT 1.50,
    approval_status    VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    approved_by        UUID,
    approved_at        TIMESTAMPTZ,
    rejection_reason   TEXT,
    calculated_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status             SMALLINT     NOT NULL DEFAULT 1,
    is_active          BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by         UUID         NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by         UUID         NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by         UUID,
    deleted_at         TIMESTAMPTZ,
    row_version        BIGINT       NOT NULL DEFAULT 1,
    remarks            TEXT,
    CONSTRAINT pk_att_overtime_entries PRIMARY KEY (overtime_entry_id),
    CONSTRAINT ck_att_overtime_entries_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_att_overtime_entries_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_att_overtime_entries_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_att_overtime_entries_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_att_overtime_entries_minutes CHECK (ot_minutes > 0 AND ot_minutes <= 1440),
    CONSTRAINT ck_att_overtime_entries_type CHECK (
        ot_type IN ('WEEKDAY', 'WEEKEND', 'HOLIDAY')
    ),
    CONSTRAINT ck_att_overtime_entries_multiplier CHECK (multiplier >= 1.00),
    CONSTRAINT ck_att_overtime_entries_approval CHECK (
        approval_status IN ('PENDING', 'APPROVED', 'REJECTED')
    ),
    CONSTRAINT ck_att_overtime_entries_approval_pair CHECK (
        (approval_status = 'PENDING'
            AND approved_by IS NULL AND approved_at IS NULL)
        OR
        (approval_status IN ('APPROVED', 'REJECTED')
            AND approved_by IS NOT NULL AND approved_at IS NOT NULL)
    ),
    CONSTRAINT fk_att_overtime_entries_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_att_overtime_entries_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_att_overtime_entries_attendance FOREIGN KEY (tenant_id, attendance_id)
        REFERENCES polar_att.att_records (tenant_id, attendance_id),
    CONSTRAINT fk_att_overtime_entries_policy FOREIGN KEY (tenant_id, overtime_policy_id)
        REFERENCES polar_att.att_overtime_policies (tenant_id, overtime_policy_id)
);

CREATE UNIQUE INDEX uq_att_overtime_entries_tenant_employee_date
    ON polar_att.att_overtime_entries (tenant_id, employee_id, attendance_date)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_att_overtime_entries_tenant_date_status
    ON polar_att.att_overtime_entries (tenant_id, attendance_date DESC, approval_status)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_att_overtime_entries_tenant_employee
    ON polar_att.att_overtime_entries (tenant_id, employee_id, attendance_date DESC)
    WHERE is_deleted = FALSE;

ALTER TABLE polar_att.att_overtime_policies ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_overtime_policies FORCE ROW LEVEL SECURITY;
CREATE POLICY att_overtime_policies_tenant_policy ON polar_att.att_overtime_policies
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_att.att_overtime_entries ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_overtime_entries FORCE ROW LEVEL SECURITY;
CREATE POLICY att_overtime_entries_tenant_policy ON polar_att.att_overtime_entries
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_att.att_overtime_policies TO polar_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_att.att_overtime_entries TO polar_runtime;
