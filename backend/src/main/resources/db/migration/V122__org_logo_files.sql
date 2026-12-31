-- V122__org_logo_files.sql
-- GAP-M3-01: organization logo stored through the shared sys_files adapter.

ALTER TABLE polar_sys.sys_files
    DROP CONSTRAINT ck_sys_files_owner_type;

ALTER TABLE polar_sys.sys_files
    ADD CONSTRAINT ck_sys_files_owner_type CHECK (
        owner_type IN ('EMPLOYEE_DOCUMENT', 'TENANT_EXPORT', 'ORG_LOGO')
    );
