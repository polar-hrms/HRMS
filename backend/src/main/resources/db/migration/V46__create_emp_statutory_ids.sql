-- V46__create_emp_statutory_ids.sql
-- Phase 12 statutory identifiers: PAN, AADHAAR, UAN, passport, driving licence,
-- voter ID.
--
-- SECURITY: id_value_encrypted is AES-GCM ciphertext and plaintext is never
-- stored. masked_value is the only value returned to a caller without the
-- EMPLOYEE_STATUTORY_READ permission. Every decryption is audited by the
-- application service (STATUTORY_ID_VIEWED).

CREATE TABLE polar_emp.emp_employee_statutory_ids (
    statutory_id_id    UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id          UUID        NOT NULL,
    employee_id        UUID        NOT NULL,
    id_type            VARCHAR(30) NOT NULL,
    id_value_encrypted BYTEA       NOT NULL,
    masked_value       VARCHAR(32) NOT NULL,
    verification_status VARCHAR(20) NOT NULL DEFAULT 'UNVERIFIED',
    verified_at        TIMESTAMPTZ,
    verified_by        UUID,
    source             VARCHAR(20) NOT NULL DEFAULT 'HR_VERIFIED',
    status             SMALLINT    NOT NULL DEFAULT 1,
    is_active          BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted         BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by         UUID        NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by         UUID        NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by         UUID,
    deleted_at         TIMESTAMPTZ,
    row_version        BIGINT      NOT NULL DEFAULT 1,
    remarks            TEXT,
    CONSTRAINT pk_emp_employee_statutory_ids PRIMARY KEY (statutory_id_id),
    CONSTRAINT ck_emp_employee_statutory_ids_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_employee_statutory_ids_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_employee_statutory_ids_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_employee_statutory_ids_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employee_statutory_ids_type CHECK (
        id_type IN ('PAN', 'AADHAAR', 'UAN', 'PASSPORT', 'DRIVING_LICENSE', 'VOTER_ID')
    ),
    CONSTRAINT ck_emp_employee_statutory_ids_verification CHECK (
        verification_status IN ('UNVERIFIED', 'VERIFIED', 'REJECTED')
    ),
    CONSTRAINT ck_emp_employee_statutory_ids_source CHECK (
        source IN ('EMPLOYEE_UPLOAD', 'HR_VERIFIED')
    ),
    -- PAN, AADHAAR and UAN mask as AAAA****9999; shorter identifiers (passport,
    -- voter ID) keep two leading and two trailing characters instead.
    CONSTRAINT ck_emp_employee_statutory_ids_masked CHECK (
        masked_value ~ '^[A-Z0-9]{2,4}\*{4}[A-Z0-9]{2,4}$'
    ),
    CONSTRAINT ck_emp_employee_statutory_ids_verified CHECK (
        (verification_status <> 'VERIFIED')
        OR (verified_at IS NOT NULL AND verified_by IS NOT NULL)
    ),
    CONSTRAINT fk_emp_employee_statutory_ids_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_statutory_ids_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE INDEX ix_emp_employee_statutory_ids_tenant_employee
    ON polar_emp.emp_employee_statutory_ids (tenant_id, employee_id);

-- One live record per identifier type per employee.
CREATE UNIQUE INDEX uq_emp_employee_statutory_ids_tenant_employee_type
    ON polar_emp.emp_employee_statutory_ids (tenant_id, employee_id, id_type)
    WHERE is_deleted = FALSE;

ALTER TABLE polar_emp.emp_employee_statutory_ids ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_statutory_ids FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_statutory_ids_tenant_policy ON polar_emp.emp_employee_statutory_ids
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_emp.emp_employee_statutory_ids
    TO polar_runtime;
