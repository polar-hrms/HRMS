-- V44__create_emp_family.sql
-- Phase 12 employee family and nominee records.
--
-- Family identifier fields (PAN/Aadhaar/passport) are stored with AES-GCM in the
-- same format as statutory identifiers. V53 adds the nomination JSON column.

CREATE TABLE polar_emp.emp_employee_family (
    family_member_id    UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id           UUID        NOT NULL,
    employee_id         UUID        NOT NULL,
    relation            VARCHAR(30) NOT NULL,
    full_name           VARCHAR(200) NOT NULL,
    date_of_birth       DATE,
    gender_id           UUID,
    marital_status_id   UUID,
    is_nominee          BOOLEAN     NOT NULL DEFAULT FALSE,
    is_dependent        BOOLEAN     NOT NULL DEFAULT FALSE,
    contact_number      VARCHAR(30),
    id_type             VARCHAR(20),
    id_value_encrypted  BYTEA,
    masked_value        VARCHAR(32),
    verification_status VARCHAR(20) NOT NULL DEFAULT 'UNVERIFIED',
    status              SMALLINT    NOT NULL DEFAULT 1,
    is_active           BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted          BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by          UUID        NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by          UUID        NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by          UUID,
    deleted_at          TIMESTAMPTZ,
    row_version         BIGINT      NOT NULL DEFAULT 1,
    remarks             TEXT,
    CONSTRAINT pk_emp_employee_family PRIMARY KEY (family_member_id),
    CONSTRAINT ck_emp_employee_family_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_employee_family_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_employee_family_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_employee_family_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employee_family_relation CHECK (
        relation IN ('SPOUSE', 'CHILD', 'PARENT', 'SIBLING', 'DOMESTIC_PARTNER', 'OTHER')
    ),
    CONSTRAINT ck_emp_employee_family_verification CHECK (
        verification_status IN ('UNVERIFIED', 'VERIFIED', 'REJECTED')
    ),
    CONSTRAINT ck_emp_employee_family_id_type CHECK (
        id_type IS NULL OR id_type IN ('PAN', 'AADHAAR', 'PASSPORT')
    ),
    CONSTRAINT fk_emp_employee_family_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_family_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_emp_employee_family_gender FOREIGN KEY (gender_id)
        REFERENCES polar_sys.sys_genders (gender_id),
    CONSTRAINT fk_emp_employee_family_marital FOREIGN KEY (marital_status_id)
        REFERENCES polar_sys.sys_marital_statuses (marital_status_id)
);

CREATE INDEX ix_emp_employee_family_tenant_employee
    ON polar_emp.emp_employee_family (tenant_id, employee_id);

-- One nominee row per relation and name per employee.
CREATE UNIQUE INDEX uq_emp_employee_family_tenant_nominee
    ON polar_emp.emp_employee_family (tenant_id, employee_id, relation, full_name)
    WHERE is_nominee = TRUE AND is_deleted = FALSE;

ALTER TABLE polar_emp.emp_employee_family ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_family FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_family_tenant_policy ON polar_emp.emp_employee_family
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_emp.emp_employee_family
    TO polar_runtime;
