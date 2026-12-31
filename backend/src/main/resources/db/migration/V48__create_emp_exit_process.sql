-- V48__create_emp_exit_process.sql
-- Phase 12 separation workflow and clearance checklist.

CREATE TABLE polar_emp.emp_exit_process (
    exit_process_id       UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id             UUID        NOT NULL,
    employee_id           UUID        NOT NULL,
    resignation_date      DATE        NOT NULL,
    last_working_day      DATE        NOT NULL,
    exit_type             VARCHAR(30) NOT NULL DEFAULT 'RESIGNATION',
    notice_period_days    SMALLINT,
    clearance_status      VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    final_settlement_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    exit_interview_notes  TEXT,
    initiated_by          UUID        NOT NULL,
    status                SMALLINT    NOT NULL DEFAULT 1,
    is_active             BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted            BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by            UUID        NOT NULL,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by            UUID        NOT NULL,
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by            UUID,
    deleted_at            TIMESTAMPTZ,
    row_version           BIGINT      NOT NULL DEFAULT 1,
    remarks               TEXT,
    CONSTRAINT pk_emp_exit_process PRIMARY KEY (exit_process_id),
    CONSTRAINT ck_emp_exit_process_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_exit_process_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_exit_process_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_exit_process_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_exit_process_type CHECK (
        exit_type IN ('RESIGNATION', 'TERMINATION', 'RETIREMENT', 'DEATH', 'ABSCONDING')
    ),
    CONSTRAINT ck_emp_exit_process_clearance CHECK (
        clearance_status IN ('PENDING', 'IN_PROGRESS', 'COMPLETE')
    ),
    CONSTRAINT ck_emp_exit_process_settlement CHECK (
        final_settlement_status IN ('PENDING', 'IN_PROGRESS', 'COMPLETE')
    ),
    CONSTRAINT ck_emp_exit_process_notice CHECK (
        notice_period_days IS NULL OR notice_period_days >= 0
    ),
    CONSTRAINT ck_emp_exit_process_dates CHECK (last_working_day >= resignation_date),
    CONSTRAINT fk_emp_exit_process_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_emp_exit_process_tenant_exit UNIQUE (tenant_id, exit_process_id),
    CONSTRAINT fk_emp_exit_process_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE INDEX ix_emp_exit_process_tenant_employee
    ON polar_emp.emp_exit_process (tenant_id, employee_id);

-- One open exit process per employee.
CREATE UNIQUE INDEX uq_emp_exit_process_tenant_employee_open
    ON polar_emp.emp_exit_process (tenant_id, employee_id)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_emp.emp_exit_clearance_items (
    clearance_item_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id         UUID        NOT NULL,
    exit_process_id   UUID        NOT NULL,
    category          VARCHAR(20) NOT NULL,
    item_name         VARCHAR(200) NOT NULL,
    status            VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    cleared_by        UUID,
    cleared_at        TIMESTAMPTZ,
    remarks           TEXT,
    created_by        UUID        NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        UUID        NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by        UUID,
    deleted_at        TIMESTAMPTZ,
    is_deleted        BOOLEAN     NOT NULL DEFAULT FALSE,
    row_version       BIGINT      NOT NULL DEFAULT 1,
    CONSTRAINT pk_emp_exit_clearance_items PRIMARY KEY (clearance_item_id),
    CONSTRAINT ck_emp_exit_clearance_items_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_exit_clearance_items_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_exit_clearance_items_category CHECK (
        category IN ('ASSET', 'ACCESS', 'FINANCE', 'HR', 'IT')
    ),
    CONSTRAINT ck_emp_exit_clearance_items_status CHECK (
        status IN ('PENDING', 'CLEARED', 'WAIVED')
    ),
    CONSTRAINT ck_emp_exit_clearance_items_cleared CHECK (
        (status = 'PENDING' AND cleared_by IS NULL AND cleared_at IS NULL)
        OR
        (status IN ('CLEARED', 'WAIVED') AND cleared_by IS NOT NULL AND cleared_at IS NOT NULL)
    ),
    CONSTRAINT fk_emp_exit_clearance_items_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_exit_clearance_items_process FOREIGN KEY (tenant_id, exit_process_id)
        REFERENCES polar_emp.emp_exit_process (tenant_id, exit_process_id)
);

CREATE INDEX ix_emp_exit_clearance_items_tenant_process
    ON polar_emp.emp_exit_clearance_items (tenant_id, exit_process_id, category);

ALTER TABLE polar_emp.emp_exit_process ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_exit_process FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_exit_process_tenant_policy ON polar_emp.emp_exit_process
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_emp.emp_exit_clearance_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_exit_clearance_items FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_exit_clearance_items_tenant_policy ON polar_emp.emp_exit_clearance_items
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_emp.emp_exit_process, polar_emp.emp_exit_clearance_items
    TO polar_runtime;
