-- V22__create_leave_requests_balances_ledger.sql
-- Phase 7 leave transaction schema.
--
-- Tenant-owned tables (RLS policies are created in V23):
--   lev_leave_requests
--   lev_leave_balances
--   lev_leave_ledger        (append-only)
--   lev_leave_approvals     (append-only)
--
-- The balance row is a cache of the ledger (D-42). Its balance_days is
-- recomputed from the sum of ledger amounts by the service layer, and a
-- reconciliation test proves the cache never drifts.
--
-- lev_leave_ledger and lev_leave_approvals deliberately have reduced columns
-- and a trigger that rejects UPDATE and DELETE, matching the Phase 4 employee
-- history and Phase 6 attendance history pattern.

CREATE TABLE polar_lev.lev_leave_requests (
    leave_request_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id            UUID         NOT NULL,
    employee_id          UUID         NOT NULL,
    leave_type_id        UUID         NOT NULL,
    start_date           DATE         NOT NULL,
    end_date             DATE         NOT NULL,
    half_day             BOOLEAN      NOT NULL DEFAULT FALSE,
    half_day_side        VARCHAR(10),
    total_days           NUMERIC(5,2) NOT NULL,
    reason               TEXT         NOT NULL,
    request_status       VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    applied_at           TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by          UUID,
    reviewed_at          TIMESTAMPTZ,
    review_remarks       TEXT,
    cancelled_at         TIMESTAMPTZ,
    cancelled_by         UUID,
    cancellation_reason  TEXT,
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
    CONSTRAINT pk_lev_leave_requests PRIMARY KEY (leave_request_id),
    CONSTRAINT ck_lev_leave_requests_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_leave_requests_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_leave_requests_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_requests_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_lev_leave_requests_date_range CHECK (start_date <= end_date),
    CONSTRAINT ck_lev_leave_requests_half_day CHECK (
        (half_day = FALSE AND half_day_side IS NULL)
        OR
        (
            half_day = TRUE
            AND half_day_side IN ('MORNING', 'AFTERNOON')
            AND start_date = end_date
        )
    ),
    CONSTRAINT ck_lev_leave_requests_total_days CHECK (total_days > 0),
    CONSTRAINT ck_lev_leave_requests_reason CHECK (
        length(trim(reason)) BETWEEN 5 AND 2000
    ),
    CONSTRAINT ck_lev_leave_requests_request_status CHECK (
        request_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')
    ),
    CONSTRAINT ck_lev_leave_requests_review_state CHECK (
        (
            request_status IN ('APPROVED', 'REJECTED')
            AND reviewed_by IS NOT NULL
            AND reviewed_at IS NOT NULL
        )
        OR request_status IN ('PENDING', 'CANCELLED')
    ),
    CONSTRAINT ck_lev_leave_requests_cancel_state CHECK (
        (
            request_status = 'CANCELLED'
            AND cancelled_at IS NOT NULL
            AND cancelled_by IS NOT NULL
        )
        OR request_status <> 'CANCELLED'
    ),
    CONSTRAINT fk_lev_leave_requests_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_requests_employee
        FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_lev_leave_requests_type
        FOREIGN KEY (tenant_id, leave_type_id)
        REFERENCES polar_lev.lev_leave_types (tenant_id, leave_type_id),
    CONSTRAINT fk_lev_leave_requests_reviewed_by
        FOREIGN KEY (tenant_id, reviewed_by)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT fk_lev_leave_requests_cancelled_by
        FOREIGN KEY (tenant_id, cancelled_by)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT uq_lev_leave_requests_tenant_request
        UNIQUE (tenant_id, leave_request_id)
);

-- An employee may not have two PENDING or APPROVED requests whose inclusive
-- date ranges overlap. The database exclusion constraint is the authoritative
-- guard; the service translates SQLState 23P01 to LEAVE_REQUEST_OVERLAP.
ALTER TABLE polar_lev.lev_leave_requests
    ADD CONSTRAINT ex_lev_leave_requests_no_overlap
    EXCLUDE USING gist (
        tenant_id WITH =,
        employee_id WITH =,
        daterange(start_date, end_date, '[]') WITH &&
    )
    WHERE (request_status IN ('PENDING', 'APPROVED') AND is_deleted = FALSE);

CREATE INDEX ix_lev_leave_requests_tenant_employee_start
    ON polar_lev.lev_leave_requests (tenant_id, employee_id, start_date DESC);

CREATE INDEX ix_lev_leave_requests_tenant_status_applied
    ON polar_lev.lev_leave_requests (tenant_id, request_status, applied_at DESC);

CREATE TABLE polar_lev.lev_leave_balances (
    leave_balance_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id            UUID         NOT NULL,
    employee_id          UUID         NOT NULL,
    leave_type_id        UUID         NOT NULL,
    balance_year         INT          NOT NULL,
    opening_days         NUMERIC(6,2) NOT NULL DEFAULT 0,
    accrued_days         NUMERIC(6,2) NOT NULL DEFAULT 0,
    used_days            NUMERIC(6,2) NOT NULL DEFAULT 0,
    adjusted_days        NUMERIC(6,2) NOT NULL DEFAULT 0,
    carried_forward_days NUMERIC(6,2) NOT NULL DEFAULT 0,
    balance_days         NUMERIC(6,2) NOT NULL,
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
    CONSTRAINT pk_lev_leave_balances PRIMARY KEY (leave_balance_id),
    CONSTRAINT ck_lev_leave_balances_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_leave_balances_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_leave_balances_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_balances_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_lev_leave_balances_year CHECK (balance_year BETWEEN 2000 AND 2100),
    CONSTRAINT ck_lev_leave_balances_used CHECK (used_days >= 0),
    -- Negative remaining balances are permitted only when the applicable
    -- policy allows them. The service enforces that rule, so the database
    -- intentionally does not require balance_days >= 0.
    CONSTRAINT ck_lev_leave_balances_balance CHECK (
        balance_days = opening_days + accrued_days + carried_forward_days
            + adjusted_days - used_days
    ),
    CONSTRAINT fk_lev_leave_balances_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_balances_employee
        FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_lev_leave_balances_type
        FOREIGN KEY (tenant_id, leave_type_id)
        REFERENCES polar_lev.lev_leave_types (tenant_id, leave_type_id),
    CONSTRAINT uq_lev_leave_balances_tenant_employee_type_year
        UNIQUE (tenant_id, employee_id, leave_type_id, balance_year)
);

CREATE INDEX ix_lev_leave_balances_tenant_employee_year
    ON polar_lev.lev_leave_balances (tenant_id, employee_id, balance_year);

CREATE INDEX ix_lev_leave_balances_tenant_type_year
    ON polar_lev.lev_leave_balances (tenant_id, leave_type_id, balance_year);

CREATE TABLE polar_lev.lev_leave_ledger (
    leave_ledger_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL,
    employee_id     UUID         NOT NULL,
    leave_type_id   UUID         NOT NULL,
    balance_year    INT          NOT NULL,
    entry_type      VARCHAR(30)  NOT NULL,
    amount_days     NUMERIC(6,2) NOT NULL,
    reference_type  VARCHAR(30),
    reference_id    UUID,
    effective_date  DATE         NOT NULL,
    notes           TEXT,
    created_by      UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version     BIGINT       NOT NULL DEFAULT 1,
    remarks         TEXT,
    CONSTRAINT pk_lev_leave_ledger PRIMARY KEY (leave_ledger_id),
    CONSTRAINT ck_lev_leave_ledger_entry_type CHECK (
        entry_type IN (
            'OPENING',
            'ACCRUAL',
            'DEDUCTION',
            'REFUND',
            'ADJUSTMENT',
            'CARRY_FORWARD_IN',
            'CARRY_FORWARD_OUT',
            'EXPIRY'
        )
    ),
    CONSTRAINT ck_lev_leave_ledger_amount CHECK (amount_days <> 0),
    CONSTRAINT ck_lev_leave_ledger_reference_type CHECK (
        reference_type IS NULL
        OR reference_type IN ('LEAVE_REQUEST', 'MANUAL', 'SYSTEM')
    ),
    CONSTRAINT ck_lev_leave_ledger_reference_pair CHECK (
        (reference_type IS NULL AND reference_id IS NULL)
        OR (reference_type IS NOT NULL AND reference_id IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_ledger_year CHECK (balance_year BETWEEN 2000 AND 2100),
    CONSTRAINT ck_lev_leave_ledger_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_lev_leave_ledger_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_ledger_employee
        FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_lev_leave_ledger_type
        FOREIGN KEY (tenant_id, leave_type_id)
        REFERENCES polar_lev.lev_leave_types (tenant_id, leave_type_id)
);

CREATE INDEX ix_lev_leave_ledger_tenant_employee_type_year_date
    ON polar_lev.lev_leave_ledger
        (tenant_id, employee_id, leave_type_id, balance_year, effective_date DESC);

CREATE INDEX ix_lev_leave_ledger_tenant_reference
    ON polar_lev.lev_leave_ledger (tenant_id, reference_type, reference_id);

-- At most one DEDUCTION entry per leave request. This is the database-level
-- duplicate-deduction guard in addition to the request-row review lock.
CREATE UNIQUE INDEX uq_lev_leave_ledger_request_deduction
    ON polar_lev.lev_leave_ledger
        (tenant_id, reference_id, entry_type)
    WHERE reference_type = 'LEAVE_REQUEST' AND entry_type = 'DEDUCTION';

CREATE OR REPLACE FUNCTION polar_lev.fn_lev_leave_ledger_append_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'lev_leave_ledger is append-only';
END;
$$;

CREATE TRIGGER trg_lev_leave_ledger_append_only
    BEFORE UPDATE OR DELETE ON polar_lev.lev_leave_ledger
    FOR EACH ROW
    EXECUTE FUNCTION polar_lev.fn_lev_leave_ledger_append_only();

CREATE TABLE polar_lev.lev_leave_approvals (
    leave_approval_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id         UUID        NOT NULL,
    leave_request_id  UUID        NOT NULL,
    action            VARCHAR(20) NOT NULL,
    acted_by          UUID        NOT NULL,
    acted_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by        UUID        NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version       BIGINT      NOT NULL DEFAULT 1,
    remarks           TEXT,
    CONSTRAINT pk_lev_leave_approvals PRIMARY KEY (leave_approval_id),
    CONSTRAINT ck_lev_leave_approvals_action CHECK (
        action IN ('APPROVED', 'REJECTED', 'CANCELLED')
    ),
    CONSTRAINT ck_lev_leave_approvals_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_lev_leave_approvals_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_approvals_request
        FOREIGN KEY (tenant_id, leave_request_id)
        REFERENCES polar_lev.lev_leave_requests (tenant_id, leave_request_id),
    CONSTRAINT fk_lev_leave_approvals_acted_by
        FOREIGN KEY (tenant_id, acted_by)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id)
);

CREATE INDEX ix_lev_leave_approvals_tenant_request_acted
    ON polar_lev.lev_leave_approvals
        (tenant_id, leave_request_id, acted_at DESC);

CREATE OR REPLACE FUNCTION polar_lev.fn_lev_leave_approvals_append_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'lev_leave_approvals is append-only';
END;
$$;

CREATE TRIGGER trg_lev_leave_approvals_append_only
    BEFORE UPDATE OR DELETE ON polar_lev.lev_leave_approvals
    FOR EACH ROW
    EXECUTE FUNCTION polar_lev.fn_lev_leave_approvals_append_only();
