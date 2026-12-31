-- V6__create_runtime_role.sql
-- The application connects as this restricted runtime role. Flyway connects as
-- the database owner (polar_app in local development) because schema and role
-- management require elevated privileges.
--
-- The password is supplied by Flyway from APP_DB_RUNTIME_PASSWORD. It must match
-- backend/.env exactly.

CREATE ROLE polar_runtime
    LOGIN
    PASSWORD '#{runtimePassword}'
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOBYPASSRLS;

GRANT USAGE ON SCHEMA polar_tenant, polar_iam, polar_sys TO polar_runtime;

GRANT SELECT, INSERT, UPDATE, DELETE
    ON ALL TABLES IN SCHEMA polar_tenant, polar_iam, polar_sys
    TO polar_runtime;

GRANT USAGE
    ON ALL SEQUENCES IN SCHEMA polar_tenant, polar_iam, polar_sys
    TO polar_runtime;

-- Future tables created by the migration/owner role inherit the same grants.
ALTER DEFAULT PRIVILEGES IN SCHEMA polar_tenant
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA polar_iam
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA polar_sys
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_tenant
    GRANT USAGE ON SEQUENCES TO polar_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA polar_iam
    GRANT USAGE ON SEQUENCES TO polar_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA polar_sys
    GRANT USAGE ON SEQUENCES TO polar_runtime;
