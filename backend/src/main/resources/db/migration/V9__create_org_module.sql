-- V9__create_org_module.sql
-- Phase 4 organization module tables.
--
-- polar_org is created in V1 and must not be recreated here.
--
-- Tenant-owned tables (RLS policies are created in V11):
--   org_organization_profiles
--   org_departments
--   org_designations
--   org_branches
--   org_work_locations
--   org_employment_types
--
-- Every table carries the mandatory common columns from DATABASE_DESIGN.md
-- section 5. Composite foreign keys keep tenant ownership inside the tenant
-- boundary. Tenant-scoped business keys are unique per tenant only.

CREATE TABLE polar_org.org_organization_profiles (
    organization_profile_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                 UUID         NOT NULL,
    legal_name                VARCHAR(200),
    logo_url                  VARCHAR(500),
    website                   VARCHAR(200),
    business_email            VARCHAR(255),
    contact_number            VARCHAR(30),
    address_line1             VARCHAR(200),
    address_line2             VARCHAR(200),
    city                      VARCHAR(100),
    state                     VARCHAR(100),
    pin_code                  VARCHAR(10),
    country                   VARCHAR(2)   NOT NULL DEFAULT 'IN',
    timezone                  VARCHAR(50)  NOT NULL DEFAULT 'Asia/Kolkata',
    date_format               VARCHAR(20)  NOT NULL DEFAULT 'DD-MM-YYYY',
    week_start                SMALLINT     NOT NULL DEFAULT 1,
    financial_year_start_month SMALLINT    NOT NULL DEFAULT 4,
    default_working_days      SMALLINT     NOT NULL DEFAULT 5,
    employee_code_prefix      VARCHAR(10)  NOT NULL DEFAULT 'VRE',
    employee_code_next_number BIGINT       NOT NULL DEFAULT 1,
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
    CONSTRAINT pk_org_organization_profiles PRIMARY KEY (organization_profile_id),
    CONSTRAINT ck_org_organization_profiles_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_organization_profiles_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_organization_profiles_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_organization_profiles_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_organization_profiles_pin_code CHECK (
        pin_code IS NULL OR pin_code ~ '^[1-9][0-9]{5}$'
    ),
    CONSTRAINT ck_org_organization_profiles_country CHECK (char_length(country) = 2),
    CONSTRAINT ck_org_organization_profiles_week_start CHECK (week_start BETWEEN 1 AND 7),
    CONSTRAINT ck_org_organization_profiles_fy_month CHECK (financial_year_start_month BETWEEN 1 AND 12),
    CONSTRAINT ck_org_organization_profiles_working_days CHECK (default_working_days BETWEEN 1 AND 7),
    CONSTRAINT ck_org_organization_profiles_next_number CHECK (employee_code_next_number >= 1),
    CONSTRAINT fk_org_organization_profiles_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    -- One organization profile per tenant. The unique constraint also provides
    -- the tenant_id-leading index required for every tenant-owned table.
    CONSTRAINT uq_org_organization_profiles_tenant UNIQUE (tenant_id)
);

CREATE TABLE polar_org.org_departments (
    department_id        UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id            UUID         NOT NULL,
    department_code      VARCHAR(40)  NOT NULL,
    department_name      VARCHAR(150) NOT NULL,
    parent_department_id UUID,
    description          TEXT,
    status               SMALLINT     NOT NULL DEFAULT 1,
    is_active            BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted           BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by           UUID         NOT NULL,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by           UUID         NOT NULL,
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by           UUID,
    deleted_at           TIMESTAMPTZ,
    row_version          BIGINT       NOT NULL DEFAULT 1,
    remarks              TEXT,
    CONSTRAINT pk_org_departments PRIMARY KEY (department_id),
    CONSTRAINT ck_org_departments_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_departments_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_departments_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_departments_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_departments_not_self_parent CHECK (parent_department_id <> department_id),
    CONSTRAINT fk_org_departments_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_departments_tenant_department UNIQUE (tenant_id, department_id),
    CONSTRAINT fk_org_departments_parent FOREIGN KEY (tenant_id, parent_department_id)
        REFERENCES polar_org.org_departments (tenant_id, department_id)
);

CREATE UNIQUE INDEX uq_org_departments_tenant_code
    ON polar_org.org_departments (tenant_id, department_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_departments_tenant_id
    ON polar_org.org_departments (tenant_id);

CREATE INDEX ix_org_departments_tenant_parent
    ON polar_org.org_departments (tenant_id, parent_department_id);

CREATE TABLE polar_org.org_designations (
    designation_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    designation_code VARCHAR(40)  NOT NULL,
    designation_name VARCHAR(150) NOT NULL,
    description      TEXT,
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
    CONSTRAINT pk_org_designations PRIMARY KEY (designation_id),
    CONSTRAINT ck_org_designations_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_designations_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_designations_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_designations_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_org_designations_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_designations_tenant_designation UNIQUE (tenant_id, designation_id)
);

CREATE UNIQUE INDEX uq_org_designations_tenant_code
    ON polar_org.org_designations (tenant_id, designation_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_designations_tenant_id
    ON polar_org.org_designations (tenant_id);

CREATE TABLE polar_org.org_branches (
    branch_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL,
    branch_code   VARCHAR(40)  NOT NULL,
    branch_name   VARCHAR(150) NOT NULL,
    address_line1 VARCHAR(200),
    address_line2 VARCHAR(200),
    city          VARCHAR(100),
    state         VARCHAR(100),
    pin_code      VARCHAR(10),
    country       VARCHAR(2)   NOT NULL DEFAULT 'IN',
    timezone      VARCHAR(50),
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
    CONSTRAINT pk_org_branches PRIMARY KEY (branch_id),
    CONSTRAINT ck_org_branches_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_branches_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_branches_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_branches_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_branches_pin_code CHECK (
        pin_code IS NULL OR pin_code ~ '^[1-9][0-9]{5}$'
    ),
    CONSTRAINT ck_org_branches_country CHECK (char_length(country) = 2),
    CONSTRAINT fk_org_branches_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_branches_tenant_branch UNIQUE (tenant_id, branch_id)
);

CREATE UNIQUE INDEX uq_org_branches_tenant_code
    ON polar_org.org_branches (tenant_id, branch_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_branches_tenant_id
    ON polar_org.org_branches (tenant_id);

CREATE TABLE polar_org.org_work_locations (
    work_location_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id          UUID         NOT NULL,
    branch_id          UUID         NOT NULL,
    work_location_code VARCHAR(40)  NOT NULL,
    work_location_name VARCHAR(150) NOT NULL,
    address_line1      VARCHAR(200),
    address_line2      VARCHAR(200),
    city               VARCHAR(100),
    state              VARCHAR(100),
    pin_code           VARCHAR(10),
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
    CONSTRAINT pk_org_work_locations PRIMARY KEY (work_location_id),
    CONSTRAINT ck_org_work_locations_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_work_locations_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_work_locations_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_work_locations_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_org_work_locations_pin_code CHECK (
        pin_code IS NULL OR pin_code ~ '^[1-9][0-9]{5}$'
    ),
    CONSTRAINT fk_org_work_locations_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_work_locations_tenant_location UNIQUE (tenant_id, work_location_id),
    CONSTRAINT fk_org_work_locations_branch FOREIGN KEY (tenant_id, branch_id)
        REFERENCES polar_org.org_branches (tenant_id, branch_id)
);

CREATE UNIQUE INDEX uq_org_work_locations_tenant_code
    ON polar_org.org_work_locations (tenant_id, work_location_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_work_locations_tenant_id
    ON polar_org.org_work_locations (tenant_id);

CREATE INDEX ix_org_work_locations_tenant_branch
    ON polar_org.org_work_locations (tenant_id, branch_id);

CREATE TABLE polar_org.org_employment_types (
    employment_type_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id            UUID         NOT NULL,
    employment_type_code VARCHAR(40)  NOT NULL,
    employment_type_name VARCHAR(100) NOT NULL,
    description          TEXT,
    status               SMALLINT     NOT NULL DEFAULT 1,
    is_active            BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted           BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by           UUID         NOT NULL,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by           UUID         NOT NULL,
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by           UUID,
    deleted_at           TIMESTAMPTZ,
    row_version          BIGINT       NOT NULL DEFAULT 1,
    remarks              TEXT,
    CONSTRAINT pk_org_employment_types PRIMARY KEY (employment_type_id),
    CONSTRAINT ck_org_employment_types_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_org_employment_types_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_org_employment_types_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_org_employment_types_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_org_employment_types_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT uq_org_employment_types_tenant_type UNIQUE (tenant_id, employment_type_id)
);

CREATE UNIQUE INDEX uq_org_employment_types_tenant_code
    ON polar_org.org_employment_types (tenant_id, employment_type_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_org_employment_types_tenant_id
    ON polar_org.org_employment_types (tenant_id);
