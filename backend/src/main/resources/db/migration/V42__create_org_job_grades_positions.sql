-- V42__create_org_job_grades_positions.sql
-- Phase 12 organization depth, part 2: job grades, cost centers, positions.
--
-- Salary bands are stored as plain numeric ranges. Payroll processing and salary
-- calculation are explicitly out of scope (PRD section 1.3); this table only
-- records the band configured for a grade.

CREATE TABLE polar_org.org_job_grades (
    job_grade_id      UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id         UUID          NOT NULL,
    grade_code        VARCHAR(40)   NOT NULL,
    grade_name        VARCHAR(120)  NOT NULL,
    level             SMALLINT      NOT NULL,
    salary_band_min   NUMERIC(14, 2),
    salary_band_max   NUMERIC(14, 2),
    currency_id       UUID,
    description       TEXT,
    status            SMALLINT      NOT NULL DEFAULT 1,
    is_active         BOOLEAN       NOT NULL DEFAULT TRUE,
    is_deleted        BOOLEAN       NOT NULL DEFAULT FALSE,
    created_by        UUID          NOT NULL,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        UUID          NOT NULL,
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by        UUID,
    deleted_at        TIMESTAMPTZ,
    row_version       BIGINT        NOT NULL DEFAULT 1,
    remarks           TEXT,
    CONSTRAINT pk_org_job_grades PRIMARY KEY (job_grade_id),
    CONSTRAINT ck_org_job_grades_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_job_grades_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_job_grades_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_job_grades_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_job_grades_level CHECK (level BETWEEN 1 AND 20),
    CONSTRAINT ck_org_job_grades_band CHECK (
        salary_band_min IS NULL OR salary_band_max IS NULL OR salary_band_min <= salary_band_max
    ),
    CONSTRAINT ck_org_job_grades_band_non_negative CHECK (
        (salary_band_min IS NULL OR salary_band_min >= 0)
        AND (salary_band_max IS NULL OR salary_band_max >= 0)
    ),
    CONSTRAINT fk_org_job_grades_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_job_grades_tenant_grade UNIQUE (tenant_id, job_grade_id),
    CONSTRAINT fk_org_job_grades_currency FOREIGN KEY (currency_id)
        REFERENCES polar_sys.sys_currencies (currency_id)
);

CREATE UNIQUE INDEX uq_org_job_grades_tenant_code
    ON polar_org.org_job_grades (tenant_id, grade_code)
    WHERE is_deleted = FALSE;

CREATE UNIQUE INDEX uq_org_job_grades_tenant_level
    ON polar_org.org_job_grades (tenant_id, level)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_job_grades_tenant_id
    ON polar_org.org_job_grades (tenant_id);

CREATE TABLE polar_org.org_cost_centers (
    cost_center_id        UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id             UUID         NOT NULL,
    cost_center_code      VARCHAR(40)  NOT NULL,
    cost_center_name      VARCHAR(150) NOT NULL,
    parent_cost_center_id UUID,
    manager_employee_id   UUID,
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
    CONSTRAINT pk_org_cost_centers PRIMARY KEY (cost_center_id),
    CONSTRAINT ck_org_cost_centers_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_cost_centers_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_cost_centers_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_cost_centers_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_cost_centers_not_self_parent CHECK (
        parent_cost_center_id <> cost_center_id
    ),
    CONSTRAINT fk_org_cost_centers_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_cost_centers_tenant_center UNIQUE (tenant_id, cost_center_id),
    CONSTRAINT fk_org_cost_centers_parent FOREIGN KEY (tenant_id, parent_cost_center_id)
        REFERENCES polar_org.org_cost_centers (tenant_id, cost_center_id),
    CONSTRAINT fk_org_cost_centers_manager FOREIGN KEY (tenant_id, manager_employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE UNIQUE INDEX uq_org_cost_centers_tenant_code
    ON polar_org.org_cost_centers (tenant_id, cost_center_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_cost_centers_tenant_id
    ON polar_org.org_cost_centers (tenant_id);

CREATE INDEX ix_org_cost_centers_tenant_parent
    ON polar_org.org_cost_centers (tenant_id, parent_cost_center_id);

CREATE TABLE polar_org.org_positions (
    position_id           UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id             UUID          NOT NULL,
    position_code         VARCHAR(40)   NOT NULL,
    position_title        VARCHAR(150)  NOT NULL,
    job_grade_id          UUID,
    department_id         UUID,
    work_location_id      UUID,
    designation_id        UUID,
    fte_budget            NUMERIC(4, 2) NOT NULL DEFAULT 1.00,
    status                VARCHAR(20)   NOT NULL DEFAULT 'OPEN',
    incumbent_employee_id UUID,
    description           TEXT,
    is_active             BOOLEAN       NOT NULL DEFAULT TRUE,
    is_deleted            BOOLEAN       NOT NULL DEFAULT FALSE,
    created_by            UUID          NOT NULL,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by            UUID          NOT NULL,
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by            UUID,
    deleted_at            TIMESTAMPTZ,
    row_version           BIGINT        NOT NULL DEFAULT 1,
    remarks               TEXT,
    CONSTRAINT pk_org_positions PRIMARY KEY (position_id),
    CONSTRAINT ck_org_positions_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_positions_status CHECK (status IN ('OPEN', 'FILLED', 'ON_HOLD')),
    CONSTRAINT ck_org_positions_active CHECK (is_active = (is_deleted = FALSE)),
    CONSTRAINT ck_org_positions_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_positions_fte CHECK (fte_budget > 0 AND fte_budget <= 10),
    -- A filled position must name its incumbent and no other status may.
    CONSTRAINT ck_org_positions_incumbent CHECK (
        (status = 'FILLED' AND incumbent_employee_id IS NOT NULL)
        OR (status <> 'FILLED' AND incumbent_employee_id IS NULL)
    ),
    CONSTRAINT fk_org_positions_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_positions_tenant_position UNIQUE (tenant_id, position_id),
    CONSTRAINT fk_org_positions_grade FOREIGN KEY (tenant_id, job_grade_id)
        REFERENCES polar_org.org_job_grades (tenant_id, job_grade_id),
    CONSTRAINT fk_org_positions_department FOREIGN KEY (tenant_id, department_id)
        REFERENCES polar_org.org_departments (tenant_id, department_id),
    CONSTRAINT fk_org_positions_location FOREIGN KEY (tenant_id, work_location_id)
        REFERENCES polar_org.org_work_locations (tenant_id, work_location_id),
    CONSTRAINT fk_org_positions_designation FOREIGN KEY (tenant_id, designation_id)
        REFERENCES polar_org.org_designations (tenant_id, designation_id),
    CONSTRAINT fk_org_positions_incumbent FOREIGN KEY (tenant_id, incumbent_employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE UNIQUE INDEX uq_org_positions_tenant_code
    ON polar_org.org_positions (tenant_id, position_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_positions_tenant_id
    ON polar_org.org_positions (tenant_id);

CREATE INDEX ix_org_positions_tenant_status
    ON polar_org.org_positions (tenant_id, status);

CREATE INDEX ix_org_positions_tenant_department
    ON polar_org.org_positions (tenant_id, department_id);

-- One filled position per employee.
CREATE UNIQUE INDEX uq_org_positions_tenant_incumbent
    ON polar_org.org_positions (tenant_id, incumbent_employee_id)
    WHERE status = 'FILLED' AND is_deleted = FALSE AND incumbent_employee_id IS NOT NULL;

-- ---------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------

ALTER TABLE polar_org.org_job_grades ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_job_grades FORCE ROW LEVEL SECURITY;
CREATE POLICY org_job_grades_tenant_policy ON polar_org.org_job_grades
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_cost_centers ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_cost_centers FORCE ROW LEVEL SECURITY;
CREATE POLICY org_cost_centers_tenant_policy ON polar_org.org_cost_centers
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_positions ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_positions FORCE ROW LEVEL SECURITY;
CREATE POLICY org_positions_tenant_policy ON polar_org.org_positions
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_org.org_job_grades, polar_org.org_cost_centers, polar_org.org_positions
    TO polar_runtime;
