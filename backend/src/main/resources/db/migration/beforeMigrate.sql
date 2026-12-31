-- PA-18: V79 creates a global unique index on active tenant user emails.
-- If an existing database already has duplicates, fail before migration with an
-- actionable operator message instead of a raw index-creation error.
-- Fresh databases have no tenant_users table yet, so this block is a no-op.
DO $$
DECLARE
    duplicate_groups bigint;
BEGIN
    IF to_regclass('polar_tenant.tenant_users') IS NULL THEN
        RETURN;
    END IF;
    SELECT count(*) INTO duplicate_groups
    FROM (
        SELECT lower(email)
        FROM polar_tenant.tenant_users
        WHERE is_deleted = FALSE
        GROUP BY lower(email)
        HAVING count(*) > 1
    ) duplicates;
    IF duplicate_groups > 0 THEN
        RAISE EXCEPTION 'PA-18: % duplicate active tenant user email group(s) found. V79 cannot create the global unique email index until each duplicate is resolved. Follow the "Duplicate tenant user emails (PA-18)" runbook in docs/OPERATIONS.md, then restart or re-run the migration.', duplicate_groups
            USING ERRCODE = 'unique_violation';
    END IF;
END
$$;
