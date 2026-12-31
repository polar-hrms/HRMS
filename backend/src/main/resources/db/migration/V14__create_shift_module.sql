-- V14__create_shift_module.sql
-- Phase 5 shift-management schema.
--
-- polar_shift is created in V1 and must not be recreated here.
--
-- Tenant-owned tables (RLS policies are created in V15):
--   shift_shifts
--   shift_working_days
--   shift_assignments
--
-- Overnight shifts are stored exactly as entered (for example 22:00 -> 06:00)
-- and are never normalized to 22:00 -> 30:00. is_overnight is a generated
-- column, so the database is the single source of truth for the next-day flag.
--
-- Assignments are effective-dated and protected by a GiST exclusion
-- constraint. btree_gist supplies the equality operator classes required for
-- the UUID tenant and employee columns.

CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE polar_shift.shift_shifts (
    shift_id                 UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                UUID         NOT NULL,
    shift_code               VARCHAR(40)  NOT NULL,
    shift_name               VARCHAR(150) NOT NULL,
    start_time               TIME         NOT NULL,
    end_time                 TIME         NOT NULL,
    break_duration_minutes   INT          NOT NULL DEFAULT 0,
    grace_period_minutes     INT          NOT NULL DEFAULT 0,
    is_overnight             BOOLEAN      NOT NULL
        GENERATED ALWAYS AS (end_time <= start_time) STORED,
    description              TEXT,
    status                   SMALLINT     NOT NULL DEFAULT 1,
    is_active                BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted               BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by               UUID         NOT NULL,
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by               UUID         NOT NULL,
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by               UUID,
    deleted_at               TIMESTAMPTZ,
    row_version              BIGINT       NOT NULL DEFAULT 1,
    remarks                  TEXT,
    CONSTRAINT pk_shift_shifts PRIMARY KEY (shift_id),
    CONSTRAINT ck_shift_shifts_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_shift_shifts_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_shift_shifts_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_shift_shifts_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_shift_shifts_code_format CHECK (shift_code ~ '^[A-Z0-9-]{2,40}$'),
    CONSTRAINT ck_shift_shifts_time_range CHECK (start_time <> end_time),
    CONSTRAINT ck_shift_shifts_break_duration CHECK (
        break_duration_minutes BETWEEN 0 AND 240
    ),
    CONSTRAINT ck_shift_shifts_grace_period CHECK (
        grace_period_minutes BETWEEN 0 AND 120
    ),
    CONSTRAINT fk_shift_shifts_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    -- Parent side of the composite foreign keys from working days and
    -- assignments.
    CONSTRAINT uq_shift_shifts_tenant_shift UNIQUE (tenant_id, shift_id)
);

CREATE UNIQUE INDEX uq_shift_shifts_tenant_code
    ON polar_shift.shift_shifts (tenant_id, shift_code)
    WHERE is_deleted = FALSE;

-- Active-shift list and status filters.
CREATE INDEX ix_shift_shifts_tenant_active
    ON polar_shift.shift_shifts (tenant_id, is_active, is_deleted);

CREATE TABLE polar_shift.shift_working_days (
    shift_working_day_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id            UUID        NOT NULL,
    shift_id             UUID        NOT NULL,
    day_of_week          SMALLINT    NOT NULL,
    status               SMALLINT    NOT NULL DEFAULT 1,
    is_active            BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted           BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by           UUID        NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by           UUID        NOT NULL,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by           UUID,
    deleted_at           TIMESTAMPTZ,
    row_version          BIGINT      NOT NULL DEFAULT 1,
    remarks              TEXT,
    CONSTRAINT pk_shift_working_days PRIMARY KEY (shift_working_day_id),
    CONSTRAINT ck_shift_working_days_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_shift_working_days_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_shift_working_days_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_shift_working_days_row_version CHECK (row_version >= 1),
    -- 1 = Monday ... 7 = Sunday, matching org_organization_profiles.week_start.
    CONSTRAINT ck_shift_working_days_day_of_week CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT fk_shift_working_days_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_shift_working_days_shift FOREIGN KEY (tenant_id, shift_id)
        REFERENCES polar_shift.shift_shifts (tenant_id, shift_id),
    CONSTRAINT uq_shift_working_days_tenant_shift_day
        UNIQUE (tenant_id, shift_id, day_of_week)
);

CREATE INDEX ix_shift_working_days_tenant_shift
    ON polar_shift.shift_working_days (tenant_id, shift_id);

CREATE TABLE polar_shift.shift_assignments (
    shift_assignment_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    employee_id         UUID         NOT NULL,
    shift_id            UUID         NOT NULL,
    effective_from      DATE         NOT NULL,
    effective_to        DATE,
    assigned_by         UUID         NOT NULL,
    change_reason       VARCHAR(500),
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
    CONSTRAINT pk_shift_assignments PRIMARY KEY (shift_assignment_id),
    CONSTRAINT ck_shift_assignments_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_shift_assignments_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_shift_assignments_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_shift_assignments_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_shift_assignments_effective_dates CHECK (
        effective_to IS NULL OR effective_to >= effective_from
    ),
    CONSTRAINT fk_shift_assignments_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_shift_assignments_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_shift_assignments_shift FOREIGN KEY (tenant_id, shift_id)
        REFERENCES polar_shift.shift_shifts (tenant_id, shift_id),
    CONSTRAINT fk_shift_assignments_assigned_by FOREIGN KEY (tenant_id, assigned_by)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    -- One employee cannot have two overlapping live assignments. Adjacent
    -- ranges such as [2026-01-01, 2026-01-31] and [2026-02-01, ...) do not
    -- overlap because the bounds are inclusive.
    CONSTRAINT ex_shift_assignments_no_overlap EXCLUDE USING gist (
        tenant_id WITH =,
        employee_id WITH =,
        daterange(effective_from, effective_to, '[]') WITH &&
    ) WHERE (is_deleted = FALSE)
);

CREATE INDEX ix_shift_assignments_tenant_employee_from
    ON polar_shift.shift_assignments (tenant_id, employee_id, effective_from DESC);

CREATE INDEX ix_shift_assignments_tenant_shift_from
    ON polar_shift.shift_assignments (tenant_id, shift_id, effective_from DESC);
