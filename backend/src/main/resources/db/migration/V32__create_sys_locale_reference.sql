-- V32__create_sys_locale_reference.sql
-- Phase 11 locale reference masters: currencies, languages, timezones, date and
-- number formats. PLATFORM-owned, therefore NO row-level security.

CREATE TABLE polar_sys.sys_currencies (
    currency_id    UUID         NOT NULL DEFAULT gen_random_uuid(),
    iso_code       CHAR(3)      NOT NULL,
    numeric_code   SMALLINT,
    name           VARCHAR(100) NOT NULL,
    symbol         VARCHAR(10),
    decimal_digits SMALLINT     NOT NULL DEFAULT 2,
    is_default     BOOLEAN      NOT NULL DEFAULT FALSE,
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
    CONSTRAINT pk_sys_currencies PRIMARY KEY (currency_id),
    CONSTRAINT ck_sys_currencies_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_currencies_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_currencies_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_currencies_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_currencies_iso_code CHECK (iso_code ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_sys_currencies_decimal_digits CHECK (decimal_digits BETWEEN 0 AND 4)
);

CREATE UNIQUE INDEX uq_sys_currencies_iso_code ON polar_sys.sys_currencies (iso_code);
CREATE UNIQUE INDEX uq_sys_currencies_default
    ON polar_sys.sys_currencies ((is_default))
    WHERE is_default = TRUE AND is_deleted = FALSE;

CREATE TABLE polar_sys.sys_languages (
    language_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    iso_code      VARCHAR(10)  NOT NULL,
    name          VARCHAR(100) NOT NULL,
    native_name   VARCHAR(100),
    is_default    BOOLEAN      NOT NULL DEFAULT FALSE,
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
    CONSTRAINT pk_sys_languages PRIMARY KEY (language_id),
    CONSTRAINT ck_sys_languages_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_languages_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_languages_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_languages_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_sys_languages_iso_code ON polar_sys.sys_languages (iso_code);
CREATE UNIQUE INDEX uq_sys_languages_default
    ON polar_sys.sys_languages ((is_default))
    WHERE is_default = TRUE AND is_deleted = FALSE;

CREATE TABLE polar_sys.sys_timezones (
    timezone_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    zone_name     VARCHAR(60)  NOT NULL,
    display_name  VARCHAR(120) NOT NULL,
    utc_offset    VARCHAR(10)  NOT NULL,
    dst_flag      BOOLEAN      NOT NULL DEFAULT FALSE,
    is_default    BOOLEAN      NOT NULL DEFAULT FALSE,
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
    CONSTRAINT pk_sys_timezones PRIMARY KEY (timezone_id),
    CONSTRAINT ck_sys_timezones_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_timezones_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_timezones_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_timezones_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_sys_timezones_zone_name ON polar_sys.sys_timezones (zone_name);
CREATE UNIQUE INDEX uq_sys_timezones_default
    ON polar_sys.sys_timezones ((is_default))
    WHERE is_default = TRUE AND is_deleted = FALSE;

CREATE TABLE polar_sys.sys_date_formats (
    date_format_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    code           VARCHAR(20)  NOT NULL,
    pattern        VARCHAR(30)  NOT NULL,
    example        VARCHAR(30)  NOT NULL,
    is_default     BOOLEAN      NOT NULL DEFAULT FALSE,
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
    CONSTRAINT pk_sys_date_formats PRIMARY KEY (date_format_id),
    CONSTRAINT ck_sys_date_formats_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_date_formats_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_date_formats_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_date_formats_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_sys_date_formats_code ON polar_sys.sys_date_formats (code);
CREATE UNIQUE INDEX uq_sys_date_formats_default
    ON polar_sys.sys_date_formats ((is_default))
    WHERE is_default = TRUE AND is_deleted = FALSE;

CREATE TABLE polar_sys.sys_number_formats (
    number_format_id CHAR(2)      NOT NULL,
    name             VARCHAR(60)  NOT NULL,
    decimal_separator CHAR(1)     NOT NULL,
    thousand_separator CHAR(1)    NOT NULL,
    example          VARCHAR(30)  NOT NULL,
    is_default       BOOLEAN      NOT NULL DEFAULT FALSE,
    status           SMALLINT     NOT NULL DEFAULT 1,
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by       UUID         NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by       UUID         NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by       UUID,
    deleted_at       TIMESTAMPTZ,
    row_version      BIGINT       NOT NULL DEFAULT 1,
    remarks          TEXT,
    CONSTRAINT pk_sys_number_formats PRIMARY KEY (number_format_id),
    CONSTRAINT ck_sys_number_formats_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_number_formats_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_number_formats_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_number_formats_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_number_formats_code CHECK (number_format_id IN ('IN', 'US', 'EU'))
);

CREATE UNIQUE INDEX uq_sys_number_formats_default
    ON polar_sys.sys_number_formats ((is_default))
    WHERE is_default = TRUE AND is_deleted = FALSE;

-- ---------------------------------------------------------------------------
-- Seeds
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_currencies
    (iso_code, numeric_code, name, symbol, decimal_digits, is_default, created_by, updated_by)
VALUES
    ('INR', 356, 'Indian Rupee', 'Rs', 2, TRUE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('USD', 840, 'US Dollar', '$', 2, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EUR', 978, 'Euro', 'EUR', 2, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('GBP', 826, 'Pound Sterling', 'GBP', 2, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('AED', 784, 'UAE Dirham', 'AED', 2, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SGD', 702, 'Singapore Dollar', 'SGD', 2, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('AUD', 36, 'Australian Dollar', 'AUD', 2, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('CAD', 124, 'Canadian Dollar', 'CAD', 2, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('JPY', 392, 'Japanese Yen', 'JPY', 0, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SAR', 682, 'Saudi Riyal', 'SAR', 2, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_languages
    (iso_code, name, native_name, is_default, created_by, updated_by)
VALUES
    ('en', 'English', 'English', TRUE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('hi', 'Hindi', 'Hindi', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ta', 'Tamil', 'Tamil', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('te', 'Telugu', 'Telugu', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('kn', 'Kannada', 'Kannada', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ml', 'Malayalam', 'Malayalam', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('mr', 'Marathi', 'Marathi', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('bn', 'Bengali', 'Bengali', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('gu', 'Gujarati', 'Gujarati', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('pa', 'Punjabi', 'Punjabi', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_timezones
    (zone_name, display_name, utc_offset, dst_flag, is_default, created_by, updated_by)
VALUES
    ('Asia/Kolkata', 'India Standard Time (India)', '+05:30', FALSE, TRUE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('Asia/Dubai', 'Gulf Standard Time (UAE)', '+04:00', FALSE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('Asia/Singapore', 'Singapore Standard Time', '+08:00', FALSE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('Asia/Tokyo', 'Japan Standard Time', '+09:00', FALSE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('Asia/Shanghai', 'China Standard Time', '+08:00', FALSE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('Australia/Sydney', 'Australian Eastern Time', '+10:00', TRUE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('Europe/London', 'Greenwich Mean Time (UK)', '+00:00', TRUE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('Europe/Berlin', 'Central European Time', '+01:00', TRUE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('America/New_York', 'Eastern Time (US)', '-05:00', TRUE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('America/Chicago', 'Central Time (US)', '-06:00', TRUE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('America/Los_Angeles', 'Pacific Time (US)', '-08:00', TRUE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('UTC', 'Coordinated Universal Time', '+00:00', FALSE, FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_date_formats
    (code, pattern, example, is_default, created_by, updated_by)
VALUES
    ('DD-MM-YYYY', 'dd-MM-yyyy', '31-12-2026', TRUE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('DD/MM/YYYY', 'dd/MM/yyyy', '31/12/2026', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('MM-DD-YYYY', 'MM-dd-yyyy', '12-31-2026', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('YYYY-MM-DD', 'yyyy-MM-dd', '2026-12-31', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_number_formats
    (number_format_id, name, decimal_separator, thousand_separator, example, is_default, created_by, updated_by)
VALUES
    ('IN', 'Indian', '.', ',', '12,34,567.89', TRUE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('US', 'US', '.', ',', '1,234,567.89', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EU', 'European', ',', '.', '1.234.567,89', FALSE, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;
