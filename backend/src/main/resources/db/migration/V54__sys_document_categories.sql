-- V54__sys_document_categories.sql
-- Global document categories. Platform-owned reference data, no RLS.

CREATE TABLE polar_sys.sys_document_categories (
    document_category_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    code                 VARCHAR(40)  NOT NULL,
    name                 VARCHAR(120) NOT NULL,
    description          VARCHAR(255),
    sort_order           INTEGER      NOT NULL DEFAULT 0,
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
    CONSTRAINT pk_sys_document_categories PRIMARY KEY (document_category_id),
    CONSTRAINT ck_sys_document_categories_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_document_categories_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_document_categories_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_document_categories_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_document_categories_code_format CHECK (code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_document_categories_code
    ON polar_sys.sys_document_categories (code);

INSERT INTO polar_sys.sys_document_categories
    (code, name, description, sort_order, created_by, updated_by)
VALUES
    ('ID_PROOF', 'Identity proof', 'Government-issued identity documents', 10,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ADDRESS_PROOF', 'Address proof', 'Utility bills, rent agreements and similar', 20,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EDUCATION', 'Education', 'Degrees, marksheets and certificates', 30,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('EXPERIENCE', 'Experience', 'Relieving letters and experience certificates', 40,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('BANK', 'Bank', 'Cancelled cheques and bank letters', 50,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('STATUTORY', 'Statutory', 'PF, ESI and other statutory filings', 60,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('MEDICAL', 'Medical', 'Medical certificates and fitness reports', 70,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('OTHER', 'Other', 'Any document that does not fit another category', 80,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

ALTER TABLE polar_emp.emp_employee_documents
    ADD COLUMN document_category_id UUID;

ALTER TABLE polar_emp.emp_employee_documents
    ADD CONSTRAINT fk_emp_employee_documents_category
        FOREIGN KEY (document_category_id)
        REFERENCES polar_sys.sys_document_categories (document_category_id);

CREATE INDEX ix_emp_employee_documents_tenant_category
    ON polar_emp.emp_employee_documents (tenant_id, document_category_id);
