-- V33__create_sys_code_sets.sql
-- Phase 11 hierarchical lookup replacement for hardcoded enums.
-- PLATFORM-owned reference data; NO row-level security.

CREATE TABLE polar_sys.sys_code_sets (
    code_set_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    code          VARCHAR(60)  NOT NULL,
    name          VARCHAR(120) NOT NULL,
    description   VARCHAR(255),
    status        SMALLINT     NOT NULL DEFAULT 1,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by    UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by    UUID         NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by    UUID,
    deleted_at    TIMESTAMPTZ,
    row_version   BIGINT       NOT NULL DEFAULT 1,
    remarks       TEXT,
    CONSTRAINT pk_sys_code_sets PRIMARY KEY (code_set_id),
    CONSTRAINT ck_sys_code_sets_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_code_sets_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_code_sets_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_code_sets_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_code_sets_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_code_sets_code ON polar_sys.sys_code_sets (code);

CREATE TABLE polar_sys.sys_codes (
    code_id       UUID         NOT NULL DEFAULT gen_random_uuid(),
    code_set_id   UUID         NOT NULL,
    parent_code_id UUID,
    code          VARCHAR(60)  NOT NULL,
    label         VARCHAR(150) NOT NULL,
    sort_order    INTEGER      NOT NULL DEFAULT 0,
    status        SMALLINT     NOT NULL DEFAULT 1,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by    UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by    UUID         NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by    UUID,
    deleted_at    TIMESTAMPTZ,
    row_version   BIGINT       NOT NULL DEFAULT 1,
    remarks       TEXT,
    CONSTRAINT pk_sys_codes PRIMARY KEY (code_id),
    CONSTRAINT fk_sys_codes_code_set FOREIGN KEY (code_set_id)
        REFERENCES polar_sys.sys_code_sets (code_set_id),
    CONSTRAINT fk_sys_codes_parent FOREIGN KEY (parent_code_id)
        REFERENCES polar_sys.sys_codes (code_id),
    CONSTRAINT ck_sys_codes_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_codes_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_codes_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_codes_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_codes_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_codes_set_code
    ON polar_sys.sys_codes (code_set_id, code);
CREATE INDEX idx_sys_codes_code_set_id ON polar_sys.sys_codes (code_set_id);
CREATE INDEX idx_sys_codes_parent_code_id ON polar_sys.sys_codes (parent_code_id);

-- ---------------------------------------------------------------------------
-- Seeds
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_code_sets (code, name, description, created_by, updated_by)
VALUES
    ('GENDER', 'Gender', 'Gender values used across employee and family records', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_STATUS', 'Attendance Status', 'Attendance record status values', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_REQUEST_STATUS', 'Leave Request Status', 'Leave request workflow status values', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYMENT_STATUS', 'Employment Status', 'Employee lifecycle status values', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('MARITAL_STATUS', 'Marital Status', 'Marital status values', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_codes
    (code_set_id, code, label, sort_order, created_by, updated_by)
SELECT cs.code_set_id, v.code, v.label, v.sort_order,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_sys.sys_code_sets cs
JOIN (VALUES
    ('GENDER', 'MALE', 'Male', 10),
    ('GENDER', 'FEMALE', 'Female', 20),
    ('GENDER', 'NON_BINARY', 'Non-binary', 30),
    ('GENDER', 'PREFER_NOT_TO_SAY', 'Prefer not to say', 40),
    ('ATTENDANCE_STATUS', 'PRESENT', 'Present', 10),
    ('ATTENDANCE_STATUS', 'ABSENT', 'Absent', 20),
    ('ATTENDANCE_STATUS', 'HALF_DAY', 'Half Day', 30),
    ('ATTENDANCE_STATUS', 'WEEKLY_OFF', 'Weekly Off', 40),
    ('ATTENDANCE_STATUS', 'HOLIDAY', 'Holiday', 50),
    ('ATTENDANCE_STATUS', 'ON_LEAVE', 'On Leave', 60),
    ('ATTENDANCE_STATUS', 'WORK_FROM_HOME', 'Work From Home', 70),
    ('ATTENDANCE_STATUS', 'NOT_MARKED', 'Not Marked', 80),
    ('LEAVE_REQUEST_STATUS', 'PENDING', 'Pending', 10),
    ('LEAVE_REQUEST_STATUS', 'APPROVED', 'Approved', 20),
    ('LEAVE_REQUEST_STATUS', 'REJECTED', 'Rejected', 30),
    ('LEAVE_REQUEST_STATUS', 'CANCELLED', 'Cancelled', 40),
    ('EMPLOYMENT_STATUS', 'ACTIVE', 'Active', 10),
    ('EMPLOYMENT_STATUS', 'INACTIVE', 'Inactive', 20),
    ('EMPLOYMENT_STATUS', 'ON_NOTICE', 'On Notice', 30),
    ('EMPLOYMENT_STATUS', 'TERMINATED', 'Terminated', 40),
    ('MARITAL_STATUS', 'SINGLE', 'Single', 10),
    ('MARITAL_STATUS', 'MARRIED', 'Married', 20),
    ('MARITAL_STATUS', 'DIVORCED', 'Divorced', 30),
    ('MARITAL_STATUS', 'WIDOWED', 'Widowed', 40),
    ('MARITAL_STATUS', 'SEPARATED', 'Separated', 50)
) AS v(code_set_code, code, label, sort_order) ON v.code_set_code = cs.code
ON CONFLICT DO NOTHING;
