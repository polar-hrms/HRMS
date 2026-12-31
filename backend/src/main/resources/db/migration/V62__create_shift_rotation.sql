-- V62__create_shift_rotation.sql
-- Phase 13 rotational shift patterns.
--
-- A pattern is a cycle of (shift, days_count) entries stored as JSONB. The
-- assignment anchors one employee to a pattern with an effective date and a
-- pattern offset, so two employees on the same pattern can start on different
-- days of the cycle. EmployeeShiftLookup resolves the shift for a date from the
-- pattern before falling back to a normal effective-dated assignment.

CREATE TABLE polar_shift.shift_rotation_patterns (
    rotation_pattern_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    pattern_code        VARCHAR(40)  NOT NULL,
    pattern_name        VARCHAR(150) NOT NULL,
    cycle_days          INT          NOT NULL,
    shift_sequence      JSONB        NOT NULL,
    description         TEXT,
    status              SMALLINT     NOT NULL DEFAULT 1,
    is_active           BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted          BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by          UUID         NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by          UUID         NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by          UUID,
    deleted_at          TIMESTAMPTZ,
    row_version         BIGINT       NOT NULL DEFAULT 1,
    remarks             TEXT,
    CONSTRAINT pk_shift_rotation_patterns PRIMARY KEY (rotation_pattern_id),
    CONSTRAINT ck_shift_rotation_patterns_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_shift_rotation_patterns_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_shift_rotation_patterns_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_shift_rotation_patterns_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_shift_rotation_patterns_code_format CHECK (
        pattern_code ~ '^[A-Z0-9-]{2,40}$'
    ),
    CONSTRAINT ck_shift_rotation_patterns_cycle CHECK (cycle_days BETWEEN 1 AND 366),
    CONSTRAINT ck_shift_rotation_patterns_sequence CHECK (
        jsonb_typeof(shift_sequence) = 'array'
        AND jsonb_array_length(shift_sequence) BETWEEN 1 AND 50
    ),
    CONSTRAINT fk_shift_rotation_patterns_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_shift_rotation_patterns_tenant_pattern
        UNIQUE (tenant_id, rotation_pattern_id)
);

CREATE UNIQUE INDEX uq_shift_rotation_patterns_tenant_code
    ON polar_shift.shift_rotation_patterns (tenant_id, pattern_code)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_shift.shift_rotation_assignments (
    rotation_assignment_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id              UUID        NOT NULL,
    employee_id            UUID        NOT NULL,
    rotation_pattern_id    UUID        NOT NULL,
    pattern_offset         INT         NOT NULL DEFAULT 0,
    effective_from         DATE        NOT NULL,
    effective_to           DATE,
    assigned_by            UUID        NOT NULL,
    change_reason          VARCHAR(500),
    status                 SMALLINT    NOT NULL DEFAULT 1,
    is_active              BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted             BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by             UUID        NOT NULL,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by             UUID        NOT NULL,
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by             UUID,
    deleted_at             TIMESTAMPTZ,
    row_version            BIGINT      NOT NULL DEFAULT 1,
    remarks                TEXT,
    CONSTRAINT pk_shift_rotation_assignments PRIMARY KEY (rotation_assignment_id),
    CONSTRAINT ck_shift_rotation_assignments_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_shift_rotation_assignments_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_shift_rotation_assignments_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_shift_rotation_assignments_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_shift_rotation_assignments_offset CHECK (pattern_offset >= 0),
    CONSTRAINT ck_shift_rotation_assignments_dates CHECK (
        effective_to IS NULL OR effective_to >= effective_from
    ),
    CONSTRAINT fk_shift_rotation_assignments_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_shift_rotation_assignments_employee
        FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_shift_rotation_assignments_pattern
        FOREIGN KEY (tenant_id, rotation_pattern_id)
        REFERENCES polar_shift.shift_rotation_patterns (tenant_id, rotation_pattern_id),
    CONSTRAINT uq_shift_rotation_assignments_tenant_assignment
        UNIQUE (tenant_id, rotation_assignment_id)
);

CREATE INDEX ix_shift_rotation_assignments_employee
    ON polar_shift.shift_rotation_assignments (tenant_id, employee_id, effective_from DESC)
    WHERE is_deleted = FALSE;

-- Parent key used by the shift swap foreign key below.
ALTER TABLE polar_shift.shift_assignments
    ADD CONSTRAINT uq_shift_assignments_tenant_assignment
    UNIQUE (tenant_id, shift_assignment_id);

ALTER TABLE polar_shift.shift_rotation_patterns ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_shift.shift_rotation_patterns FORCE ROW LEVEL SECURITY;
CREATE POLICY shift_rotation_patterns_tenant_policy
    ON polar_shift.shift_rotation_patterns
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_shift.shift_rotation_assignments ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_shift.shift_rotation_assignments FORCE ROW LEVEL SECURITY;
CREATE POLICY shift_rotation_assignments_tenant_policy
    ON polar_shift.shift_rotation_assignments
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_shift.shift_rotation_patterns TO polar_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_shift.shift_rotation_assignments TO polar_runtime;
