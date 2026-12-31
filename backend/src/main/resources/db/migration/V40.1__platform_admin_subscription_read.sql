-- ---------------------------------------------------------------------------
-- V40.1 - Platform-admin read access to tenant subscriptions
-- ---------------------------------------------------------------------------
-- The billing dashboard aggregates subscription state across every tenant.
-- RLS on tenant_subscriptions / tenant_feature_usage is FORCEd, so the runtime
-- role cannot read other tenants' rows even inside a platform transaction.
--
-- These two policies are additive (Postgres ORs permissive policies) and
-- SELECT-only: platform admins gain a read-only cross-tenant view for billing,
-- while tenant isolation for every other path is unchanged. The
-- app.is_platform_admin flag is set transaction-locally by
-- PlatformAdminTransactionCallback, so it never leaks to tenant transactions.
-- ---------------------------------------------------------------------------

CREATE POLICY tenant_subscriptions_platform_read ON polar_tenant.tenant_subscriptions
    FOR SELECT
    USING (current_setting('app.is_platform_admin', true) = 'true');

CREATE POLICY tenant_feature_usage_platform_read ON polar_tenant.tenant_feature_usage
    FOR SELECT
    USING (current_setting('app.is_platform_admin', true) = 'true');
