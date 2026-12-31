-- V57__create_att_missing_punches.sql
-- Phase 13 scheduler-detected missing check-in/check-out records.
--
-- MissingPunchDetectionJob scans the previous day's attendance for employees
-- with a shift: no check-in, no check-out, or both. One row per employee per
-- attendance date; regularizing the row links it to the attendance
-- regularization request that resolved it.

-- Parent key for the composite regularization foreign key below.
ALTER TABLE polar_att.att_regularization_requests
    ADD CONSTRAINT uq_att_regularization_requests_tenant_request
    UNIQUE (tenant_id, regularization_request_id);

CREATE TABLE polar_att.att_missing_punches (
    missing_punch_id           UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                  UUID        NOT NULL,
    employee_id                UUID        NOT NULL,
    attendance_id              UUID,
    attendance_date            DATE        NOT NULL,
    expected_check_in_at       TIMESTAMPTZ,
    expected_check_out_at      TIMESTAMPTZ,
    actual_check_in_at         TIMESTAMPTZ,
    actual_check_out_at        TIMESTAMPTZ,
    gap_in_minutes             INT,
    gap_out_minutes            INT,
    punch_status               VARCHAR(20) NOT NULL DEFAULT 'AUTO_DETECTED',
    detected_at                TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    regularization_request_id  UUID,
    resolved_by                UUID,
    resolved_at                TIMESTAMPTZ,
    status                     SMALLINT    NOT NULL DEFAULT 1,
    is_active                  BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted                 BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by                 UUID        NOT NULL,
    created_at                 TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                 UUID        NOT NULL,
    updated_at                 TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                 UUID,
    deleted_at                 TIMESTAMPTZ,
    row_version                BIGINT      NOT NULL DEFAULT 1,
    remarks                    TEXT,
    CONSTRAINT pk_att_missing_punches PRIMARY KEY (missing_punch_id),
    CONSTRAINT ck_att_missing_punches_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_att_missing_punches_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_att_missing_punches_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_att_missing_punches_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_att_missing_punches_punch_status CHECK (
        punch_status IN ('AUTO_DETECTED', 'REGULARIZED', 'IGNORED')
    ),
    CONSTRAINT ck_att_missing_punches_gaps CHECK (
        (gap_in_minutes IS NULL OR gap_in_minutes > 0)
        AND (gap_out_minutes IS NULL OR gap_out_minutes > 0)
        AND (gap_in_minutes IS NOT NULL OR gap_out_minutes IS NOT NULL)
    ),
    CONSTRAINT ck_att_missing_punches_resolution CHECK (
        (punch_status = 'AUTO_DETECTED'
            AND regularization_request_id IS NULL
            AND resolved_by IS NULL AND resolved_at IS NULL)
        OR
        (punch_status = 'REGULARIZED'
            AND regularization_request_id IS NOT NULL
            AND resolved_by IS NOT NULL AND resolved_at IS NOT NULL)
        OR
        (punch_status = 'IGNORED'
            AND resolved_by IS NOT NULL AND resolved_at IS NOT NULL)
    ),
    CONSTRAINT fk_att_missing_punches_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_att_missing_punches_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_att_missing_punches_attendance FOREIGN KEY (tenant_id, attendance_id)
        REFERENCES polar_att.att_records (tenant_id, attendance_id),
    CONSTRAINT fk_att_missing_punches_regularization
        FOREIGN KEY (tenant_id, regularization_request_id)
        REFERENCES polar_att.att_regularization_requests (tenant_id, regularization_request_id)
);

CREATE UNIQUE INDEX uq_att_missing_punches_tenant_employee_date
    ON polar_att.att_missing_punches (tenant_id, employee_id, attendance_date)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_att_missing_punches_tenant_date_status
    ON polar_att.att_missing_punches (tenant_id, attendance_date DESC, punch_status)
    WHERE is_deleted = FALSE;

ALTER TABLE polar_att.att_missing_punches ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_att.att_missing_punches FORCE ROW LEVEL SECURITY;
CREATE POLICY att_missing_punches_tenant_policy ON polar_att.att_missing_punches
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_att.att_missing_punches TO polar_runtime;
