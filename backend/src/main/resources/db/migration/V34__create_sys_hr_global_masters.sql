-- V34__create_sys_hr_global_masters.sql
-- Phase 11 global HR masters that replace tenant-owned equivalents.
-- PLATFORM-owned reference data; NO row-level security.

CREATE TABLE polar_sys.sys_employment_types (
    employment_type_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    code               VARCHAR(40)  NOT NULL,
    name               VARCHAR(120) NOT NULL,
    description        VARCHAR(255),
    sort_order         INTEGER      NOT NULL DEFAULT 0,
    status             SMALLINT     NOT NULL DEFAULT 1,
    is_active          BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by         UUID         NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by         UUID         NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by         UUID,
    deleted_at         TIMESTAMPTZ,
    row_version        BIGINT       NOT NULL DEFAULT 1,
    remarks            TEXT,
    CONSTRAINT pk_sys_employment_types PRIMARY KEY (employment_type_id),
    CONSTRAINT ck_sys_employment_types_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_employment_types_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_employment_types_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_employment_types_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_employment_types_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_employment_types_code ON polar_sys.sys_employment_types (code);

CREATE TABLE polar_sys.sys_genders (
    gender_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
    code          VARCHAR(40)  NOT NULL,
    name          VARCHAR(80)  NOT NULL,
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
    CONSTRAINT pk_sys_genders PRIMARY KEY (gender_id),
    CONSTRAINT ck_sys_genders_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_genders_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_genders_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_genders_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_genders_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_genders_code ON polar_sys.sys_genders (code);

CREATE TABLE polar_sys.sys_marital_statuses (
    marital_status_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    code              VARCHAR(40) NOT NULL,
    name              VARCHAR(80) NOT NULL,
    sort_order        INTEGER     NOT NULL DEFAULT 0,
    status            SMALLINT    NOT NULL DEFAULT 1,
    is_active         BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted        BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by        UUID        NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        UUID        NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by        UUID,
    deleted_at        TIMESTAMPTZ,
    row_version       BIGINT      NOT NULL DEFAULT 1,
    remarks           TEXT,
    CONSTRAINT pk_sys_marital_statuses PRIMARY KEY (marital_status_id),
    CONSTRAINT ck_sys_marital_statuses_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_marital_statuses_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_marital_statuses_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_marital_statuses_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_marital_statuses_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_marital_statuses_code ON polar_sys.sys_marital_statuses (code);

-- ---------------------------------------------------------------------------
-- Seeds
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_employment_types (code, name, description, sort_order, created_by, updated_by)
VALUES
    ('PERMANENT', 'Permanent', 'On the permanent payroll of the establishment', 10, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('CONTRACT', 'Contract', 'Fixed-term or third-party contract engagement', 20, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('INTERN', 'Intern', 'Internship engagement with a defined end date', 30, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('TRAINEE', 'Trainee', 'Trainee on a structured development programme', 40, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('CONSULTANT', 'Consultant', 'Independent consultant or retained adviser', 50, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_genders (code, name, sort_order, created_by, updated_by)
VALUES
    ('MALE', 'Male', 10, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('FEMALE', 'Female', 20, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('NON_BINARY', 'Non-binary', 30, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('PREFER_NOT_TO_SAY', 'Prefer not to say', 40, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_marital_statuses (code, name, sort_order, created_by, updated_by)
VALUES
    ('SINGLE', 'Single', 10, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('MARRIED', 'Married', 20, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('DIVORCED', 'Divorced', 30, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('WIDOWED', 'Widowed', 40, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SEPARATED', 'Separated', 50, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;
