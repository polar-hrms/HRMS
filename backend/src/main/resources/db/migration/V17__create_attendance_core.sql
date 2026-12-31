-- V17__create_attendance_core.sql
-- Phase 6 attendance core schema.
--
-- polar_att is created in V1 and must not be recreated here.
--
-- Tenant-owned tables (RLS policies are created in V19):
--   att_policies
--   att_holidays
--   att_records
--   att_attendance_history
--
-- Attendance records are unique per employee per attendance date. The
-- attendance date is the date on which the shift starts (D-33), so an
-- overnight shift that starts on 2026-01-01 and ends on 2026-01-02 is stored
-- with attendance_date = 2026-01-01.
--
-- The record snapshots the expected shift window and the calculated metrics.
-- Later edits to a shift definition therefore do not rewrite historical
-- attendance calculations.
--
-- att_attendance_history is append-only. It has no updated/deleted/active
-- columns and a trigger rejects UPDATE and DELETE, matching the Phase 4
-- employee-history pattern.

CREATE TABLE polar_att.att_policies (
    attendance_policy_id          UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                     UUID         NOT NULL,
    policy_name                   VARCHAR(150) NOT NULL,
    standard_start_time           TIME         NOT NULL DEFAULT '09:00',
    standard_end_time             TIME         NOT NULL DEFAULT '18:00',
    grace_period_minutes          INT          NOT NULL DEFAULT 10,
    early_departure_grace_minutes INT          NOT NULL DEFAULT 0,
    half_day_minimum_minutes      INT          NOT NULL DEFAULT 240,
    full_day_minimum_minutes      INT          NOT NULL DEFAULT 480,
    -- 1 = Monday ... 7 = Sunday, matching shift_working_days.day_of_week.
    weekly_off_days               INT[]        NOT NULL DEFAULT '{6,7}'::INT[],
    max_regularization_days_back  INT          NOT NULL DEFAULT 30,
    description                   TEXT,
    status                        SMALLINT     NOT NULL DEFAULT 1,
    is_active                     BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                    UUID         NOT NULL,
    created_at                    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                    UUID         NOT NULL,
    updated_at                    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                    UUID,
    deleted_at                    TIMESTAMPTZ,
    row_version                   BIGINT       NOT NULL DEFAULT 1,
    remarks                       TEXT,
    CONSTRAINT pk_att_policies PRIMARY KEY (attendance_policy_id),
    CONSTRAINT ck_att_policies_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_att_policies_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_att_policies_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_att_policies_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_att_policies_time_range CHECK (standard_start_time <> standard_end_time),
    CONSTRAINT ck_att_policies_grace CHECK (grace_period_minutes BETWEEN 0 AND 120),
    CONSTRAINT ck_att_policies_early_grace CHECK (
        early_departure_grace_minutes BETWEEN 0 AND 120
    ),
    CONSTRAINT ck_att_policies_half_day CHECK (half_day_minimum_minutes BETWEEN 1 AND 1440),
    CONSTRAINT ck_att_policies_full_day CHECK (
        full_day_minimum_minutes >= half_day_minimum_minutes
        AND full_day_minimum_minutes <= 1440
    ),
    CONSTRAINT ck_att_policies_weekly_off_days CHECK (
        array_length(weekly_off_days, 1) BETWEEN 1 AND 7
        AND weekly_off_days <@ ARRAY[1, 2, 3, 4, 5, 6, 7]::INT[]
    ),
    CONSTRAINT ck_att_policies_regularization_window CHECK (
        max_regularization_days_back BETWEEN 0 AND 365
    ),
    CONSTRAINT fk_att_policies_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    -- One attendance policy per tenant. This unique constraint also serves as
    -- the tenant-leading index for the tenant lookup.
    CONSTRAINT uq_att_policies_tenant UNIQUE (tenant_id)
);

CREATE TABLE polar_att.att_holidays (
    holiday_id                   UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                    UUID         NOT NULL,
    holiday_date                 DATE         NOT NULL,
    holiday_name                 VARCHAR(150) NOT NULL,
    applicable_work_location_id  UUID,
    description                  TEXT,
    status                       SMALLINT     NOT NULL DEFAULT 1,
    is_active                    BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                   UUID         NOT NULL,
    created_at                   TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                   UUID         NOT NULL,
    updated_at                   TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                   UUID,
    deleted_at                   TIMESTAMPTZ,
    row_version                  BIGINT       NOT NULL DEFAULT 1,
    remarks                      TEXT,
    CONSTRAINT pk_att_holidays PRIMARY KEY (holiday_id),
    CONSTRAINT ck_att_holidays_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_att_holidays_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_att_holidays_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_att_holidays_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_att_holidays_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_att_holidays_work_location
        FOREIGN KEY (tenant_id, applicable_work_location_id)
        REFERENCES polar_org.org_work_locations (tenant_id, work_location_id)
);

-- A date may be a tenant-wide holiday or a location-specific holiday. NULL
-- means every work location; NULLS NOT DISTINCT keeps a single tenant-wide
-- row per date.
CREATE UNIQUE INDEX uq_att_holidays_tenant_date_location
    ON polar_att.att_holidays (tenant_id, holiday_date, applicable_work_location_id)
    NULLS NOT DISTINCT
    WHERE is_deleted = FALSE;

CREATE INDEX ix_att_holidays_tenant_date
    ON polar_att.att_holidays (tenant_id, holiday_date)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_att_holidays_tenant_location_date
    ON polar_att.att_holidays (tenant_id, applicable_work_location_id, holiday_date)
    WHERE applicable_work_location_id IS NOT NULL AND is_deleted = FALSE;

CREATE TABLE polar_att.att_records (
    attendance_id             UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                 UUID         NOT NULL,
    employee_id               UUID         NOT NULL,
    attendance_date           DATE         NOT NULL,
    attendance_status         VARCHAR(20)  NOT NULL DEFAULT 'NOT_MARKED',
    shift_id                  UUID,
    shift_code                VARCHAR(40),
    shift_name                VARCHAR(150),
    shift_start_time          TIME,
    shift_end_time            TIME,
    shift_is_overnight        BOOLEAN,
    expected_start_at         TIMESTAMPTZ,
    expected_end_at           TIMESTAMPTZ,
    check_in_at               TIMESTAMPTZ,
    check_out_at              TIMESTAMPTZ,
    check_in_source           VARCHAR(10),
    check_out_source          VARCHAR(10),
    break_minutes             INT          NOT NULL DEFAULT 0,
    worked_minutes            INT,
    late_minutes              INT          NOT NULL DEFAULT 0,
    early_departure_minutes   INT          NOT NULL DEFAULT 0,
    status                    SMALLINT     NOT NULL DEFAULT 1,
    is_active                 BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                UUID         NOT NULL,
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                UUID         NOT NULL,
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                UUID,
    deleted_at                TIMESTAMPTZ,
    row_version               BIGINT       NOT NULL DEFAULT 1,
    remarks                   TEXT,
    CONSTRAINT pk_att_records PRIMARY KEY (attendance_id),
    CONSTRAINT ck_att_records_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_att_records_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_att_records_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_att_records_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_att_records_attendance_status CHECK (
        attendance_status IN (
            'PRESENT',
            'ABSENT',
            'HALF_DAY',
            'WEEKLY_OFF',
            'HOLIDAY',
            'ON_LEAVE',
            'WORK_FROM_HOME',
            'NOT_MARKED'
        )
    ),
    -- Presence statuses require a check-in. Non-presence statuses cannot carry
    -- check-in/check-out values (D-34/D-35).
    CONSTRAINT ck_att_records_status_times CHECK (
        (
            attendance_status IN ('PRESENT', 'HALF_DAY', 'WORK_FROM_HOME')
            AND check_in_at IS NOT NULL
        )
        OR
        (
            attendance_status IN ('ABSENT', 'WEEKLY_OFF', 'HOLIDAY', 'ON_LEAVE', 'NOT_MARKED')
            AND check_in_at IS NULL
            AND check_out_at IS NULL
        )
    ),
    CONSTRAINT ck_att_records_checkout_requires_checkin CHECK (
        check_out_at IS NULL OR check_in_at IS NOT NULL
    ),
    CONSTRAINT ck_att_records_checkout_after_checkin CHECK (
        check_out_at IS NULL OR check_out_at > check_in_at
    ),
    CONSTRAINT ck_att_records_check_in_source CHECK (
        (check_in_at IS NULL AND check_in_source IS NULL)
        OR
        (check_in_at IS NOT NULL AND check_in_source IN ('SELF', 'HR'))
    ),
    CONSTRAINT ck_att_records_check_out_source CHECK (
        (check_out_at IS NULL AND check_out_source IS NULL)
        OR
        (check_out_at IS NOT NULL AND check_out_source IN ('SELF', 'HR'))
    ),
    CONSTRAINT ck_att_records_break_minutes CHECK (break_minutes BETWEEN 0 AND 240),
    CONSTRAINT ck_att_records_worked_minutes CHECK (
        worked_minutes IS NULL OR worked_minutes >= 0
    ),
    CONSTRAINT ck_att_records_late_minutes CHECK (late_minutes >= 0),
    CONSTRAINT ck_att_records_early_minutes CHECK (early_departure_minutes >= 0),
    CONSTRAINT fk_att_records_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_att_records_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_att_records_shift FOREIGN KEY (tenant_id, shift_id)
        REFERENCES polar_shift.shift_shifts (tenant_id, shift_id),
    -- One live attendance record per employee per date. This is the duplicate
    -- check-in guard as well as the parent side of the history foreign key.
    CONSTRAINT uq_att_records_tenant_employee_date
        UNIQUE (tenant_id, employee_id, attendance_date),
    CONSTRAINT uq_att_records_tenant_attendance UNIQUE (tenant_id, attendance_id)
);

CREATE INDEX ix_att_records_tenant_date_status
    ON polar_att.att_records (tenant_id, attendance_date, attendance_status);

CREATE INDEX ix_att_records_tenant_employee_date
    ON polar_att.att_records (tenant_id, employee_id, attendance_date DESC);

-- Open check-in lookup used by check-out and duplicate check-in detection.
CREATE INDEX ix_att_records_tenant_employee_open
    ON polar_att.att_records (tenant_id, employee_id)
    WHERE check_in_at IS NOT NULL AND check_out_at IS NULL AND is_deleted = FALSE;

CREATE TABLE polar_att.att_attendance_history (
    attendance_history_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id             UUID        NOT NULL,
    attendance_id         UUID        NOT NULL,
    change_type           VARCHAR(40) NOT NULL,
    old_value             JSONB,
    new_value             JSONB,
    effective_from        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    changed_by            UUID        NOT NULL,
    change_reason         TEXT,
    -- Append-only exception: no updated_by, updated_at, deleted_by, deleted_at,
    -- is_deleted, or is_active columns. The trigger below is the guard.
    created_by            UUID        NOT NULL,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version           BIGINT      NOT NULL DEFAULT 1,
    remarks               TEXT,
    CONSTRAINT pk_att_attendance_history PRIMARY KEY (attendance_history_id),
    CONSTRAINT ck_att_attendance_history_change_type CHECK (
        change_type IN (
            'CHECK_IN',
            'CHECK_OUT',
            'HR_ENTRY',
            'HR_CORRECTION',
            'REGULARIZATION_APPROVED'
        )
    ),
    CONSTRAINT ck_att_attendance_history_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_att_attendance_history_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_att_attendance_history_record
        FOREIGN KEY (tenant_id, attendance_id)
        REFERENCES polar_att.att_records (tenant_id, attendance_id),
    CONSTRAINT fk_att_attendance_history_changed_by
        FOREIGN KEY (tenant_id, changed_by)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id)
);

CREATE INDEX ix_att_attendance_history_tenant_record
    ON polar_att.att_attendance_history
        (tenant_id, attendance_id, effective_from DESC, attendance_history_id);

-- History is append-only. The trigger runs before both UPDATE and DELETE and
-- raises unconditionally, so no row can be altered or removed after insert.
CREATE OR REPLACE FUNCTION polar_att.fn_att_attendance_history_append_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'att_attendance_history is append-only';
END;
$$;

CREATE TRIGGER trg_att_attendance_history_append_only
    BEFORE UPDATE OR DELETE ON polar_att.att_attendance_history
    FOR EACH ROW
    EXECUTE FUNCTION polar_att.fn_att_attendance_history_append_only();
