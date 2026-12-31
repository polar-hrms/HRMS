-- V13__emp_history_and_contact_check.sql
-- Phase 4.5 core-HR hardening: append-only employee history and a stricter
-- Indian mobile-number check on emp_employees.contact_number.
--
-- History rows are tenant-owned and receive the same RLS treatment as every
-- other Phase 4 table. The append-only trigger rejects UPDATE and DELETE even
-- when the caller owns the table, so a retained history row cannot be rewritten
-- through ordinary application or maintenance paths.

CREATE TABLE polar_emp.emp_employee_history (
    employee_history_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    employee_id         UUID         NOT NULL,
    change_type         VARCHAR(40)  NOT NULL,
    old_value           JSONB,
    new_value           JSONB,
    effective_from      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    changed_by          UUID         NOT NULL,
    change_reason       TEXT,
    -- Append-only exception: no updated_by, updated_at, deleted_by, deleted_at,
    -- is_deleted, or is_active columns. The trigger below is the guard.
    created_by          UUID         NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version         BIGINT       NOT NULL DEFAULT 1,
    remarks             TEXT,
    CONSTRAINT pk_emp_employee_history PRIMARY KEY (employee_history_id),
    CONSTRAINT ck_emp_employee_history_change_type CHECK (
        change_type IN (
            'EMPLOYMENT_STATUS',
            'DEPARTMENT',
            'DESIGNATION',
            'REPORTING_MANAGER',
            'WORK_LOCATION',
            'EMPLOYMENT_TYPE'
        )
    ),
    CONSTRAINT ck_emp_employee_history_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_emp_employee_history_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_history_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

-- Tenant-leading indexes for the two history access paths: one employee's
-- timeline and tenant-wide change-type reporting.
CREATE INDEX ix_emp_employee_history_tenant_employee_effective
    ON polar_emp.emp_employee_history
        (tenant_id, employee_id, effective_from DESC, employee_history_id);

CREATE INDEX ix_emp_employee_history_tenant_change_type
    ON polar_emp.emp_employee_history
        (tenant_id, change_type, effective_from DESC);

ALTER TABLE polar_emp.emp_employee_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_history FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_history_tenant_policy ON polar_emp.emp_employee_history
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

-- History is append-only. The trigger runs before both UPDATE and DELETE and
-- raises unconditionally, so no row can be altered or removed after insert.
CREATE OR REPLACE FUNCTION polar_emp.fn_emp_employee_history_append_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'emp_employee_history is append-only';
END;
$$;

CREATE TRIGGER trg_emp_employee_history_append_only
    BEFORE UPDATE OR DELETE ON polar_emp.emp_employee_history
    FOR EACH ROW
    EXECUTE FUNCTION polar_emp.fn_emp_employee_history_append_only();

-- Explicit grants keep the history table usable after Flyway creates it,
-- independently of the V12 default privileges. UPDATE and DELETE remain
-- available only so the trigger can produce the authoritative append-only
-- error; they are never issued by application code.
GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_emp.emp_employee_history
    TO polar_runtime;

GRANT EXECUTE
    ON FUNCTION polar_emp.fn_emp_employee_history_append_only()
    TO polar_runtime;

-- Indian mobile number: optional +91, 0091, or 0 prefix; ten digits starting
-- with 6-9; optional single space or hyphen between the country prefix and the
-- subscriber number and between the five-digit groups. NULL remains allowed.
ALTER TABLE polar_emp.emp_employees
    ADD CONSTRAINT ck_emp_employees_contact_number CHECK (
        contact_number IS NULL
        OR contact_number ~ '^(?:\+91|0091|0)?[ -]?[6-9][0-9]{4}[ -]?[0-9]{5}$'
    );
