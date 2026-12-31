-- V45__create_emp_bank_accounts.sql
-- Phase 12 employee bank accounts and the tenant data-encryption keys.
--
-- account_number_encrypted is AES-GCM ciphertext. The per-tenant data encryption
-- key (DEK) is itself wrapped with the application master key and stored in
-- emp_tenant_data_keys, so a database-only compromise yields no plaintext.

CREATE TABLE polar_emp.emp_tenant_data_keys (
    tenant_id   UUID        NOT NULL,
    wrapped_dek BYTEA       NOT NULL,
    key_version SMALLINT    NOT NULL DEFAULT 1,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_emp_tenant_data_keys PRIMARY KEY (tenant_id),
    CONSTRAINT ck_emp_tenant_data_keys_version CHECK (key_version >= 1),
    CONSTRAINT fk_emp_tenant_data_keys_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

ALTER TABLE polar_emp.emp_tenant_data_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_tenant_data_keys FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_tenant_data_keys_tenant_policy ON polar_emp.emp_tenant_data_keys
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_emp.emp_tenant_data_keys
    TO polar_runtime;

CREATE TABLE polar_emp.emp_employee_bank_accounts (
    bank_account_id         UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id               UUID         NOT NULL,
    employee_id             UUID         NOT NULL,
    account_holder_name     VARCHAR(200) NOT NULL,
    account_number_encrypted BYTEA       NOT NULL,
    account_number_masked   VARCHAR(32)  NOT NULL,
    ifsc                    VARCHAR(11)  NOT NULL,
    bank_name               VARCHAR(150) NOT NULL,
    branch                  VARCHAR(150),
    account_type            VARCHAR(20)  NOT NULL DEFAULT 'SAVINGS',
    is_primary              BOOLEAN      NOT NULL DEFAULT FALSE,
    is_verified             BOOLEAN      NOT NULL DEFAULT FALSE,
    verified_at             TIMESTAMPTZ,
    verified_by             UUID,
    status                  SMALLINT     NOT NULL DEFAULT 1,
    is_active               BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted              BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by              UUID         NOT NULL,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by              UUID         NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by              UUID,
    deleted_at              TIMESTAMPTZ,
    row_version             BIGINT       NOT NULL DEFAULT 1,
    remarks                 TEXT,
    CONSTRAINT pk_emp_employee_bank_accounts PRIMARY KEY (bank_account_id),
    CONSTRAINT ck_emp_employee_bank_accounts_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_emp_employee_bank_accounts_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_emp_employee_bank_accounts_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_emp_employee_bank_accounts_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_emp_employee_bank_accounts_type CHECK (account_type IN ('SAVINGS', 'CURRENT')),
    CONSTRAINT ck_emp_employee_bank_accounts_ifsc CHECK (ifsc ~ '^[A-Z]{4}0[A-Z0-9]{6}$'),
    CONSTRAINT ck_emp_employee_bank_accounts_masked CHECK (
        account_number_masked ~ '^\*{4}[0-9]{4}$'
    ),
    CONSTRAINT ck_emp_employee_bank_accounts_verified CHECK (
        (is_verified = FALSE AND verified_at IS NULL AND verified_by IS NULL)
        OR
        (is_verified = TRUE AND verified_at IS NOT NULL AND verified_by IS NOT NULL)
    ),
    CONSTRAINT fk_emp_employee_bank_accounts_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_emp_employee_bank_accounts_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id)
);

CREATE INDEX ix_emp_employee_bank_accounts_tenant_employee
    ON polar_emp.emp_employee_bank_accounts (tenant_id, employee_id);

CREATE UNIQUE INDEX uq_emp_employee_bank_accounts_tenant_primary
    ON polar_emp.emp_employee_bank_accounts (tenant_id, employee_id)
    WHERE is_primary = TRUE AND is_deleted = FALSE;

ALTER TABLE polar_emp.emp_employee_bank_accounts ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_bank_accounts FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_bank_accounts_tenant_policy ON polar_emp.emp_employee_bank_accounts
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_emp.emp_employee_bank_accounts
    TO polar_runtime;
