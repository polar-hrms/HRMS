-- V43__create_emp_education.sql
-- Phase 12 employee education records.

CREATE TABLE polar_emp.emp_employee_education (
    education_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL,
    employee_id    UUID         NOT NULL,
    degree         VARCHAR(200) NOT NULL,
    institution    VARCHAR(200),
    field_of_study VARCHAR(150),
    start_date     DATE,
    end_date       DATE,
    grade_or_cgpa  VARCHAR(40),
    is_highest     BOOLEAN      NOT NULL DEFAULT FALSE,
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
    CONSTRAINT pk_emp_employee_education PRIMARY KEY (education_id),
    CONSTRAINT ck_emp_employee_education_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_employee_education_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_employee_education_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_employee_education_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employee_education_dates CHECK (
        end_date IS NULL OR start_date IS NULL OR end_date >= start_date
    ),
    CONSTRAINT fk_emp_employee_education_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_education_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

-- At most one highest qualification per employee.
CREATE UNIQUE INDEX uq_emp_employee_education_tenant_employee_highest
    ON polar_emp.emp_employee_education (tenant_id, employee_id)
    WHERE is_highest = TRUE AND is_deleted = FALSE;

CREATE INDEX ix_emp_employee_education_tenant_employee
    ON polar_emp.emp_employee_education (tenant_id, employee_id, start_date DESC);

ALTER TABLE polar_emp.emp_employee_education ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_education FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_education_tenant_policy ON polar_emp.emp_employee_education
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_emp.emp_employee_education
    TO polar_runtime;
