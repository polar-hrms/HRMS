-- V10__create_emp_module.sql
-- Phase 4 core HR module tables.
--
-- polar_emp is created in V1 and must not be recreated here.
--
-- Tenant-owned tables (RLS policies are created in V11):
--   emp_employees
--   emp_employee_addresses
--   emp_employee_contacts
--   emp_employee_documents
--
-- Employee codes and official emails are unique per tenant through partial
-- unique indexes. Every reference to organization master data is a composite
-- foreign key that includes tenant_id, so cross-tenant references are rejected
-- by the database as well as by the service layer.

CREATE TABLE polar_emp.emp_employees (
    employee_id            UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id              UUID         NOT NULL,
    employee_code          VARCHAR(40)  NOT NULL,
    first_name             VARCHAR(100) NOT NULL,
    middle_name            VARCHAR(100),
    last_name              VARCHAR(100) NOT NULL,
    date_of_birth          DATE,
    gender                 VARCHAR(20),
    personal_email         VARCHAR(255),
    official_email         VARCHAR(255) NOT NULL,
    contact_number         VARCHAR(30),
    date_of_joining        DATE         NOT NULL,
    department_id          UUID,
    designation_id         UUID,
    reporting_manager_id   UUID,
    employment_type_id     UUID,
    work_location_id       UUID,
    employment_status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    qualification          VARCHAR(200),
    work_experience_years  NUMERIC(4, 1),
    profile_photo_url      VARCHAR(500),
    status                 SMALLINT     NOT NULL DEFAULT 1,
    is_active              BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted             BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by             UUID         NOT NULL,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by             UUID         NOT NULL,
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by             UUID,
    deleted_at             TIMESTAMPTZ,
    row_version            BIGINT       NOT NULL DEFAULT 1,
    remarks                TEXT,
    CONSTRAINT pk_emp_employees PRIMARY KEY (employee_id),
    CONSTRAINT ck_emp_employees_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_employees_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_employees_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_employees_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employees_employment_status CHECK (
        employment_status IN ('ACTIVE', 'INACTIVE', 'ON_NOTICE', 'TERMINATED')
    ),
    CONSTRAINT ck_emp_employees_gender CHECK (
        gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER')
    ),
    CONSTRAINT ck_emp_employees_not_own_manager CHECK (reporting_manager_id <> employee_id),
    CONSTRAINT ck_emp_employees_work_experience CHECK (
        work_experience_years IS NULL OR work_experience_years >= 0
    ),
    CONSTRAINT fk_emp_employees_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    -- Parent side of the self-referential reporting-manager foreign key.
    CONSTRAINT uq_emp_employees_tenant_employee UNIQUE (tenant_id, employee_id),
    CONSTRAINT fk_emp_employees_department FOREIGN KEY (tenant_id, department_id)
        REFERENCES polar_org.org_departments (tenant_id, department_id),
    CONSTRAINT fk_emp_employees_designation FOREIGN KEY (tenant_id, designation_id)
        REFERENCES polar_org.org_designations (tenant_id, designation_id),
    CONSTRAINT fk_emp_employees_manager FOREIGN KEY (tenant_id, reporting_manager_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_emp_employees_employment_type FOREIGN KEY (tenant_id, employment_type_id)
        REFERENCES polar_org.org_employment_types (tenant_id, employment_type_id),
    CONSTRAINT fk_emp_employees_work_location FOREIGN KEY (tenant_id, work_location_id)
        REFERENCES polar_org.org_work_locations (tenant_id, work_location_id)
);

CREATE UNIQUE INDEX uq_emp_employees_tenant_code
    ON polar_emp.emp_employees (tenant_id, employee_code)
    WHERE is_deleted = FALSE;

CREATE UNIQUE INDEX uq_emp_employees_tenant_official_email
    ON polar_emp.emp_employees (tenant_id, lower(official_email))
    WHERE is_deleted = FALSE;

CREATE INDEX ix_emp_employees_tenant_id
    ON polar_emp.emp_employees (tenant_id);

CREATE INDEX ix_emp_employees_tenant_status
    ON polar_emp.emp_employees (tenant_id, employment_status);

CREATE INDEX ix_emp_employees_tenant_manager
    ON polar_emp.emp_employees (tenant_id, reporting_manager_id);

CREATE INDEX ix_emp_employees_tenant_department
    ON polar_emp.emp_employees (tenant_id, department_id);

CREATE INDEX ix_emp_employees_tenant_designation
    ON polar_emp.emp_employees (tenant_id, designation_id);

CREATE TABLE polar_emp.emp_employee_addresses (
    employee_address_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    employee_id         UUID         NOT NULL,
    address_type        VARCHAR(20)  NOT NULL,
    address_line1       VARCHAR(200) NOT NULL,
    address_line2       VARCHAR(200),
    city                VARCHAR(100) NOT NULL,
    state               VARCHAR(100) NOT NULL,
    pin_code            VARCHAR(10),
    country             VARCHAR(2)   NOT NULL DEFAULT 'IN',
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
    CONSTRAINT pk_emp_employee_addresses PRIMARY KEY (employee_address_id),
    CONSTRAINT ck_emp_employee_addresses_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_employee_addresses_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_employee_addresses_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_employee_addresses_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employee_addresses_type CHECK (address_type IN ('CURRENT', 'PERMANENT')),
    CONSTRAINT ck_emp_employee_addresses_pin_code CHECK (
        pin_code IS NULL OR pin_code ~ '^[1-9][0-9]{5}$'
    ),
    CONSTRAINT ck_emp_employee_addresses_country CHECK (char_length(country) = 2),
    CONSTRAINT fk_emp_employee_addresses_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_addresses_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

-- At most one current and one permanent address per employee.
CREATE UNIQUE INDEX uq_emp_employee_addresses_tenant_employee_type
    ON polar_emp.emp_employee_addresses (tenant_id, employee_id, address_type)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_emp_employee_addresses_tenant_employee
    ON polar_emp.emp_employee_addresses (tenant_id, employee_id);

CREATE TABLE polar_emp.emp_employee_contacts (
    employee_contact_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    employee_id         UUID         NOT NULL,
    contact_type        VARCHAR(20)  NOT NULL,
    contact_value       VARCHAR(255) NOT NULL,
    contact_name        VARCHAR(150),
    relationship        VARCHAR(50),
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
    CONSTRAINT pk_emp_employee_contacts PRIMARY KEY (employee_contact_id),
    CONSTRAINT ck_emp_employee_contacts_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_employee_contacts_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_employee_contacts_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_employee_contacts_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employee_contacts_type CHECK (
        contact_type IN ('PERSONAL_EMAIL', 'PERSONAL_PHONE', 'EMERGENCY')
    ),
    CONSTRAINT fk_emp_employee_contacts_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_contacts_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE INDEX ix_emp_employee_contacts_tenant_employee
    ON polar_emp.emp_employee_contacts (tenant_id, employee_id);

CREATE TABLE polar_emp.emp_employee_documents (
    employee_document_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id            UUID         NOT NULL,
    employee_id          UUID         NOT NULL,
    document_type        VARCHAR(50)  NOT NULL,
    document_name        VARCHAR(200) NOT NULL,
    document_url         VARCHAR(500) NOT NULL,
    issued_date          DATE,
    expiry_date          DATE,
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
    CONSTRAINT pk_emp_employee_documents PRIMARY KEY (employee_document_id),
    CONSTRAINT ck_emp_employee_documents_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_employee_documents_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_employee_documents_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_employee_documents_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employee_documents_dates CHECK (
        expiry_date IS NULL OR issued_date IS NULL OR expiry_date >= issued_date
    ),
    CONSTRAINT fk_emp_employee_documents_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_documents_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE INDEX ix_emp_employee_documents_tenant_employee
    ON polar_emp.emp_employee_documents (tenant_id, employee_id);
