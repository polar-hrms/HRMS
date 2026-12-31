-- Cross-tenant login is email-based, so an active tenant user email must be
-- unique across the whole platform. Soft-deleted rows are excluded so the
-- address can be reused after an account is retired.
CREATE UNIQUE INDEX uq_tenant_users_email_global_active
    ON polar_tenant.tenant_users (lower(email))
    WHERE is_deleted = FALSE;
