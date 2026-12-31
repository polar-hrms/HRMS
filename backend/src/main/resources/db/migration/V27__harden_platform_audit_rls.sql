-- V27__harden_platform_audit_rls.sql
-- Phase 9 recheck: close the platform-event RLS gap.
--
-- V24 gave audit_events two permissive policies. Because PostgreSQL combines
-- permissive policies with OR, a tenant session could also see every platform
-- event (tenant_id IS NULL) at the database layer; only the application's
-- explicit tenant filter prevented the leak.
--
-- The platform policy now requires the transaction-local opt-in flag
-- app.is_platform_admin. The platform audit read path and any platform-event
-- write set it with set_config(..., true); tenant transactions never set it.
-- The setting is cleared automatically at transaction end, so it cannot leak
-- to the next request on the pooled connection.
--
-- The tenant policy from V24 is unchanged: tenant rows still require
-- app.tenant_id, and the flag alone never exposes tenant rows.

DROP POLICY audit_events_platform_policy ON polar_audit.audit_events;

CREATE POLICY audit_events_platform_policy ON polar_audit.audit_events
    FOR ALL
    USING (
        tenant_id IS NULL
        AND current_setting('app.is_platform_admin', true) = 'true'
    )
    WITH CHECK (
        tenant_id IS NULL
        AND current_setting('app.is_platform_admin', true) = 'true'
    );
