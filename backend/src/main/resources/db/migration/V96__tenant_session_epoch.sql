-- GAP-M2-01: immediate access-token invalidation on tenant suspend.
-- Bumping session_epoch on every tenant status change makes existing JWTs
-- fail validation in JwtAuthenticationFilter on their next request.

ALTER TABLE polar_tenant.tenant_tenants
    ADD COLUMN session_epoch BIGINT NOT NULL DEFAULT 0;

ALTER TABLE polar_tenant.tenant_tenants
    ADD CONSTRAINT ck_tenant_tenants_session_epoch CHECK (session_epoch >= 0);
