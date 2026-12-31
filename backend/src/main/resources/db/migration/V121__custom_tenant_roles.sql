-- V121__custom_tenant_roles.sql
-- GAP-M1-05: tenant-owned custom role codes are unique per tenant.
-- Tables and permissions already exist from V3; only the scoped unique index is added.

CREATE UNIQUE INDEX uq_iam_roles_tenant_code
    ON polar_iam.iam_roles (tenant_id, code)
    WHERE tenant_id IS NOT NULL AND is_deleted = FALSE;
