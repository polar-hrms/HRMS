-- V47__create_emp_lifecycle_events.sql
-- Phase 12 employee lifecycle event log. Append-only, like
-- emp_employee_history: the trigger rejects UPDATE and DELETE unconditionally.

CREATE TABLE polar_emp.emp_employee_lifecycle_events (
    lifecycle_event_id    UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id             UUID        NOT NULL,
    employee_id           UUID        NOT NULL,
    event_type            VARCHAR(30) NOT NULL,
    effective_date        DATE        NOT NULL,
    old_values            JSONB,
    new_values            JSONB,
    initiated_by          UUID        NOT NULL,
    approved_by           UUID,
    approved_at           TIMESTAMPTZ,
    workflow_instance_id  UUID,
    remarks               TEXT,
    -- Append-only exception: the row is never updated or deleted.
    created_by            UUID        NOT NULL,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version           BIGINT      NOT NULL DEFAULT 1,
    CONSTRAINT pk_emp_employee_lifecycle_events PRIMARY KEY (lifecycle_event_id),
    CONSTRAINT ck_emp_employee_lifecycle_events_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employee_lifecycle_events_type CHECK (
        event_type IN (
            'PROBATION_START',
            'PROBATION_END',
            'CONFIRMATION',
            'TRANSFER',
            'PROMOTION',
            'DEMOTION',
            'SEPARATION',
            'REHIRE',
            'CONTRACT_RENEWAL'
        )
    ),
    CONSTRAINT fk_emp_employee_lifecycle_events_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_lifecycle_events_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE INDEX ix_emp_employee_lifecycle_events_tenant_employee
    ON polar_emp.emp_employee_lifecycle_events
        (tenant_id, employee_id, effective_date DESC, lifecycle_event_id);

CREATE INDEX ix_emp_employee_lifecycle_events_tenant_type
    ON polar_emp.emp_employee_lifecycle_events (tenant_id, event_type, effective_date DESC);

ALTER TABLE polar_emp.emp_employee_lifecycle_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_lifecycle_events FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_lifecycle_events_tenant_policy
    ON polar_emp.emp_employee_lifecycle_events
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

CREATE OR REPLACE FUNCTION polar_emp.fn_emp_employee_lifecycle_events_append_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'emp_employee_lifecycle_events is append-only';
END;
$$;

CREATE TRIGGER trg_emp_employee_lifecycle_events_append_only
    BEFORE UPDATE OR DELETE ON polar_emp.emp_employee_lifecycle_events
    FOR EACH ROW
    EXECUTE FUNCTION polar_emp.fn_emp_employee_lifecycle_events_append_only();

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_emp.emp_employee_lifecycle_events
    TO polar_runtime;

GRANT EXECUTE
    ON FUNCTION polar_emp.fn_emp_employee_lifecycle_events_append_only()
    TO polar_runtime;
