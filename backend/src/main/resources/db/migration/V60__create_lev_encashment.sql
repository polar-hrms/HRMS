-- V60__create_lev_encashment.sql
-- Phase 13 leave encashment configuration and requests.
--
-- Encashment is a balance-reducing event: approval posts an ENCASHMENT ledger
-- entry (negative days) so the append-only ledger remains the source of truth.

CREATE TABLE polar_lev.lev_leave_encashment_policies (
    encashment_policy_id        UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                   UUID         NOT NULL,
    leave_type_id               UUID         NOT NULL,
    max_encashment_percent      NUMERIC(5,2) NOT NULL DEFAULT 50.00,
    eligibility_months          INT          NOT NULL DEFAULT 12,
    encashment_rate             VARCHAR(20)  NOT NULL DEFAULT 'BASIC',
    custom_rate_amount          NUMERIC(12,2),
    financial_year_applicability VARCHAR(20) NOT NULL DEFAULT 'CURRENT_YEAR',
    status                      SMALLINT     NOT NULL DEFAULT 1,
    is_active                   BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                  BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                  UUID         NOT NULL,
    created_at                  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                  UUID         NOT NULL,
    updated_at                  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                  UUID,
    deleted_at                  TIMESTAMPTZ,
    row_version                 BIGINT       NOT NULL DEFAULT 1,
    remarks                     TEXT,
    CONSTRAINT pk_lev_leave_encashment_policies PRIMARY KEY (encashment_policy_id),
    CONSTRAINT ck_lev_leave_encashment_policies_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_leave_encashment_policies_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_leave_encashment_policies_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_encashment_policies_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_lev_leave_encashment_policies_percent CHECK (
        max_encashment_percent > 0 AND max_encashment_percent <= 100
    ),
    CONSTRAINT ck_lev_leave_encashment_policies_eligibility CHECK (
        eligibility_months BETWEEN 0 AND 120
    ),
    CONSTRAINT ck_lev_leave_encashment_policies_rate CHECK (
        encashment_rate IN ('BASIC', 'GROSS', 'CUSTOM')
    ),
    CONSTRAINT ck_lev_leave_encashment_policies_custom_rate CHECK (
        (encashment_rate = 'CUSTOM' AND custom_rate_amount IS NOT NULL)
        OR (encashment_rate <> 'CUSTOM')
    ),
    CONSTRAINT ck_lev_leave_encashment_policies_year CHECK (
        financial_year_applicability IN ('CURRENT_YEAR', 'CARRY_FORWARD_ONLY')
    ),
    CONSTRAINT fk_lev_leave_encashment_policies_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_encashment_policies_type
        FOREIGN KEY (tenant_id, leave_type_id)
        REFERENCES polar_lev.lev_leave_types (tenant_id, leave_type_id)
);

CREATE UNIQUE INDEX uq_lev_leave_encashment_policies_tenant_type
    ON polar_lev.lev_leave_encashment_policies (tenant_id, leave_type_id)
    WHERE is_deleted = FALSE AND is_active = TRUE;

-- Parent key for the composite foreign key from requests.
ALTER TABLE polar_lev.lev_leave_encashment_policies
    ADD CONSTRAINT uq_lev_leave_encashment_policies_tenant_policy
    UNIQUE (tenant_id, encashment_policy_id);

CREATE TABLE polar_lev.lev_leave_encashment_requests (
    encashment_request_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id             UUID         NOT NULL,
    employee_id           UUID         NOT NULL,
    leave_type_id         UUID         NOT NULL,
    encashment_policy_id  UUID,
    balance_year          INT          NOT NULL,
    days_requested        NUMERIC(5,2) NOT NULL,
    encashment_value      NUMERIC(12,2) NOT NULL DEFAULT 0,
    request_status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    requested_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    approved_by           UUID,
    approved_at           TIMESTAMPTZ,
    processed_by          UUID,
    processed_at          TIMESTAMPTZ,
    review_remarks        TEXT,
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
    CONSTRAINT pk_lev_leave_encashment_requests PRIMARY KEY (encashment_request_id),
    CONSTRAINT ck_lev_leave_encashment_requests_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_leave_encashment_requests_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_leave_encashment_requests_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_encashment_requests_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_lev_leave_encashment_requests_days CHECK (
        days_requested > 0 AND days_requested <= 365
    ),
    CONSTRAINT ck_lev_leave_encashment_requests_value CHECK (encashment_value >= 0),
    CONSTRAINT ck_lev_leave_encashment_requests_year CHECK (
        balance_year BETWEEN 2000 AND 2100
    ),
    CONSTRAINT ck_lev_leave_encashment_requests_request_status CHECK (
        request_status IN ('PENDING', 'APPROVED', 'REJECTED', 'PROCESSED')
    ),
    CONSTRAINT ck_lev_leave_encashment_requests_approval CHECK (
        (request_status = 'PENDING'
            AND approved_by IS NULL AND approved_at IS NULL
            AND processed_by IS NULL AND processed_at IS NULL)
        OR
        (request_status = 'REJECTED'
            AND approved_by IS NOT NULL AND approved_at IS NOT NULL
            AND processed_by IS NULL AND processed_at IS NULL)
        OR
        (request_status = 'APPROVED'
            AND approved_by IS NOT NULL AND approved_at IS NOT NULL
            AND processed_by IS NULL AND processed_at IS NULL)
        OR
        (request_status = 'PROCESSED'
            AND approved_by IS NOT NULL AND approved_at IS NOT NULL
            AND processed_by IS NOT NULL AND processed_at IS NOT NULL)
    ),
    CONSTRAINT fk_lev_leave_encashment_requests_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_encashment_requests_employee
        FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_lev_leave_encashment_requests_type
        FOREIGN KEY (tenant_id, leave_type_id)
        REFERENCES polar_lev.lev_leave_types (tenant_id, leave_type_id),
    CONSTRAINT fk_lev_leave_encashment_requests_policy
        FOREIGN KEY (tenant_id, encashment_policy_id)
        REFERENCES polar_lev.lev_leave_encashment_policies (tenant_id, encashment_policy_id)
);

CREATE UNIQUE INDEX uq_lev_leave_encashment_requests_tenant_employee_type_year
    ON polar_lev.lev_leave_encashment_requests
        (tenant_id, employee_id, leave_type_id, balance_year)
    WHERE is_deleted = FALSE
      AND request_status IN ('PENDING', 'APPROVED', 'PROCESSED');

CREATE INDEX ix_lev_leave_encashment_requests_tenant_status
    ON polar_lev.lev_leave_encashment_requests (tenant_id, request_status, requested_at DESC)
    WHERE is_deleted = FALSE;

-- Encashment ledger vocabulary.
ALTER TABLE polar_lev.lev_leave_ledger
    DROP CONSTRAINT ck_lev_leave_ledger_entry_type;
ALTER TABLE polar_lev.lev_leave_ledger
    ADD CONSTRAINT ck_lev_leave_ledger_entry_type CHECK (
        entry_type IN (
            'OPENING',
            'ACCRUAL',
            'DEDUCTION',
            'REFUND',
            'ADJUSTMENT',
            'CARRY_FORWARD_IN',
            'CARRY_FORWARD_OUT',
            'EXPIRY',
            'ENCASHMENT'
        )
    );

ALTER TABLE polar_lev.lev_leave_ledger
    DROP CONSTRAINT ck_lev_leave_ledger_reference_type;
ALTER TABLE polar_lev.lev_leave_ledger
    ADD CONSTRAINT ck_lev_leave_ledger_reference_type CHECK (
        reference_type IS NULL
        OR reference_type IN ('LEAVE_REQUEST', 'MANUAL', 'SYSTEM', 'ENCASHMENT_REQUEST')
    );

ALTER TABLE polar_lev.lev_leave_encashment_policies ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_encashment_policies FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_encashment_policies_tenant_policy
    ON polar_lev.lev_leave_encashment_policies
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_lev.lev_leave_encashment_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_encashment_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_encashment_requests_tenant_policy
    ON polar_lev.lev_leave_encashment_requests
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_lev.lev_leave_encashment_policies TO polar_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_lev.lev_leave_encashment_requests TO polar_runtime;
