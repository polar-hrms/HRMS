-- V138__breach_affected_tenants.sql
-- PADM-017: a breach incident can link one or more affected tenants.
-- Forward-only: backfills existing affected_tenant_id values, then removes
-- the single-tenant column.

CREATE TABLE polar_priv.priv_breach_incident_affected_tenants (
    incident_id UUID         NOT NULL,
    tenant_id   UUID         NOT NULL,
    created_by  UUID         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_priv_breach_affected_tenants PRIMARY KEY (incident_id, tenant_id),
    CONSTRAINT fk_priv_breach_affected_incident FOREIGN KEY (incident_id)
        REFERENCES polar_priv.priv_breach_incidents (incident_id) ON DELETE CASCADE,
    CONSTRAINT fk_priv_breach_affected_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

INSERT INTO polar_priv.priv_breach_incident_affected_tenants
    (incident_id, tenant_id, created_by)
SELECT incident_id, affected_tenant_id, updated_by
FROM polar_priv.priv_breach_incidents
WHERE affected_tenant_id IS NOT NULL
ON CONFLICT DO NOTHING;

ALTER TABLE polar_priv.priv_breach_incidents
    DROP COLUMN affected_tenant_id;

CREATE INDEX ix_priv_breach_affected_tenant
    ON polar_priv.priv_breach_incident_affected_tenants (tenant_id, incident_id);

ALTER TABLE polar_priv.priv_breach_incident_affected_tenants ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_priv.priv_breach_incident_affected_tenants FORCE ROW LEVEL SECURITY;
CREATE POLICY priv_breach_affected_tenants_scope_policy
    ON polar_priv.priv_breach_incident_affected_tenants
    FOR ALL
    USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_priv.priv_breach_incident_affected_tenants TO polar_runtime;
