-- V35__create_sys_time_leave_masters.sql
-- Phase 11 statutory leave categories, punch types and attendance statuses.
-- PLATFORM-owned reference data; NO row-level security.

CREATE TABLE polar_sys.sys_leave_categories (
    leave_category_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    code              VARCHAR(40)  NOT NULL,
    name              VARCHAR(120) NOT NULL,
    description       VARCHAR(255),
    is_paid           BOOLEAN      NOT NULL DEFAULT TRUE,
    is_statutory      BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order        INTEGER      NOT NULL DEFAULT 0,
    status            SMALLINT     NOT NULL DEFAULT 1,
    is_active         BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by        UUID         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        UUID         NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by        UUID,
    deleted_at        TIMESTAMPTZ,
    row_version       BIGINT       NOT NULL DEFAULT 1,
    remarks           TEXT,
    CONSTRAINT pk_sys_leave_categories PRIMARY KEY (leave_category_id),
    CONSTRAINT ck_sys_leave_categories_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_leave_categories_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_leave_categories_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_leave_categories_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_leave_categories_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_leave_categories_code ON polar_sys.sys_leave_categories (code);

CREATE TABLE polar_sys.sys_punch_types (
    punch_type_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    code          VARCHAR(40)  NOT NULL,
    name          VARCHAR(120) NOT NULL,
    description   VARCHAR(255),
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
    CONSTRAINT pk_sys_punch_types PRIMARY KEY (punch_type_id),
    CONSTRAINT ck_sys_punch_types_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_punch_types_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_punch_types_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_punch_types_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_punch_types_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_punch_types_code ON polar_sys.sys_punch_types (code);

CREATE TABLE polar_sys.sys_attendance_statuses (
    attendance_status_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    code                 VARCHAR(40) NOT NULL,
    name                 VARCHAR(80) NOT NULL,
    counts_as_present    BOOLEAN     NOT NULL DEFAULT FALSE,
    sort_order           INTEGER     NOT NULL DEFAULT 0,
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
    CONSTRAINT pk_sys_attendance_statuses PRIMARY KEY (attendance_status_id),
    CONSTRAINT ck_sys_attendance_statuses_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_attendance_statuses_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_attendance_statuses_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_attendance_statuses_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_attendance_statuses_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_attendance_statuses_code ON polar_sys.sys_attendance_statuses (code);

-- ---------------------------------------------------------------------------
-- Seeds
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_leave_categories
    (code, name, description, is_paid, is_statutory, sort_order, created_by, updated_by)
VALUES
    ('EARNED', 'Earned Leave', 'Accrued paid leave', TRUE, FALSE, 10, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SICK', 'Sick Leave', 'Paid leave for illness', TRUE, FALSE, 20, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('CASUAL', 'Casual Leave', 'Short-notice paid leave', TRUE, FALSE, 30, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('MATERNITY', 'Maternity Leave', 'Statutory maternity benefit', TRUE, TRUE, 40, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('PATERNITY', 'Paternity Leave', 'Paternity benefit where applicable', TRUE, FALSE, 50, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('COMPENSATORY', 'Compensatory Off', 'Compensatory off earned for extra work', TRUE, FALSE, 60, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('BEREAVEMENT', 'Bereavement Leave', 'Leave following a death in the family', TRUE, FALSE, 70, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('MARRIAGE', 'Marriage Leave', 'Leave for the employee''s own marriage', TRUE, FALSE, 80, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('STUDY', 'Study Leave', 'Leave for examinations or study', TRUE, FALSE, 90, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('UNPAID', 'Unpaid Leave', 'Leave without pay', FALSE, FALSE, 100, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_punch_types
    (code, name, description, sort_order, created_by, updated_by)
VALUES
    ('SELF_MOBILE', 'Self (Mobile)', 'Employee punch from the mobile application', 10, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SELF_WEB', 'Self (Web)', 'Employee punch from the web application', 20, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('KIOSK', 'Kiosk', 'Punch recorded at a shared kiosk device', 30, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('BIOMETRIC', 'Biometric', 'Punch captured by a biometric device', 40, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('API', 'API', 'Punch recorded through an integration', 50, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('HR_MANUAL', 'HR Manual', 'Punch entered or corrected by HR', 60, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_attendance_statuses
    (code, name, counts_as_present, sort_order, created_by, updated_by)
VALUES
    ('PRESENT', 'Present', TRUE, 10, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ABSENT', 'Absent', FALSE, 20, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('HALF_DAY', 'Half Day', TRUE, 30, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('WEEKLY_OFF', 'Weekly Off', FALSE, 40, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('HOLIDAY', 'Holiday', FALSE, 50, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ON_LEAVE', 'On Leave', FALSE, 60, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('WORK_FROM_HOME', 'Work From Home', TRUE, 70, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('NOT_MARKED', 'Not Marked', FALSE, 80, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;
