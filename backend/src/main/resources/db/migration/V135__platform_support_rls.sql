-- V135__platform_support_rls.sql
-- PADM-023: row-level security for platforms support data that carries a
-- tenant_id. Platform operators use the transaction-local
-- app.is_platform_admin flag; tenants can read only their own rows.
-- Forward-only.

ALTER TABLE polar_sys.platform_announcement_deliveries ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_sys.platform_announcement_deliveries FORCE ROW LEVEL SECURITY;
CREATE POLICY platform_announcement_deliveries_platform_policy
    ON polar_sys.platform_announcement_deliveries
    FOR ALL
    USING (current_setting('app.is_platform_admin', true) = 'true')
    WITH CHECK (current_setting('app.is_platform_admin', true) = 'true');
CREATE POLICY platform_announcement_deliveries_tenant_read_policy
    ON polar_sys.platform_announcement_deliveries
    FOR SELECT
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_sys.platform_tenant_contact_log ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_sys.platform_tenant_contact_log FORCE ROW LEVEL SECURITY;
CREATE POLICY platform_tenant_contact_log_platform_policy
    ON polar_sys.platform_tenant_contact_log
    FOR ALL
    USING (current_setting('app.is_platform_admin', true) = 'true')
    WITH CHECK (current_setting('app.is_platform_admin', true) = 'true');

ALTER TABLE polar_sys.platform_support_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_sys.platform_support_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY platform_support_requests_platform_policy
    ON polar_sys.platform_support_requests
    FOR ALL
    USING (current_setting('app.is_platform_admin', true) = 'true')
    WITH CHECK (current_setting('app.is_platform_admin', true) = 'true');
CREATE POLICY platform_support_requests_tenant_read_policy
    ON polar_sys.platform_support_requests
    FOR SELECT
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
CREATE POLICY platform_support_requests_tenant_insert_policy
    ON polar_sys.platform_support_requests
    FOR INSERT
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_sys.platform_support_request_notes ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_sys.platform_support_request_notes FORCE ROW LEVEL SECURITY;
CREATE POLICY platform_support_request_notes_platform_policy
    ON polar_sys.platform_support_request_notes
    FOR ALL
    USING (current_setting('app.is_platform_admin', true) = 'true')
    WITH CHECK (current_setting('app.is_platform_admin', true) = 'true');
CREATE POLICY platform_support_request_notes_tenant_read_policy
    ON polar_sys.platform_support_request_notes
    FOR SELECT
    USING (EXISTS (
        SELECT 1
          FROM polar_sys.platform_support_requests r
         WHERE r.request_id = platform_support_request_notes.request_id
           AND r.tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    ));
