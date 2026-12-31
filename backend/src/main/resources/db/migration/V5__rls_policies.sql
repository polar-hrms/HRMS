-- V5__rls_policies.sql
-- Row-Level Security for Phase 2 tenant-owned tables.
--
-- Tenant-owned (RLS enabled + forced):
--   polar_tenant.tenant_users
--   polar_tenant.tenant_status_history
--   polar_iam.iam_user_role_assignments
--
-- Deliberately not tenant-owned / not RLS-policied:
--   polar_tenant.tenant_tenants       tenant registry; platform-admin scoped
--   polar_iam.iam_roles               global role catalog (tenant_id reserved)
--   polar_iam.iam_permissions         global reference data
--   polar_iam.iam_role_permissions    global reference data
--   polar_sys.sys_platform_users      platform-owned
--   polar_sys.sys_app_settings        platform-owned

ALTER TABLE polar_tenant.tenant_users ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_tenant.tenant_users FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_users_tenant_policy ON polar_tenant.tenant_users
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_tenant.tenant_status_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_tenant.tenant_status_history FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_status_history_tenant_policy ON polar_tenant.tenant_status_history
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_iam.iam_user_role_assignments ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_iam.iam_user_role_assignments FORCE ROW LEVEL SECURITY;
CREATE POLICY iam_user_role_assignments_tenant_policy ON polar_iam.iam_user_role_assignments
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
