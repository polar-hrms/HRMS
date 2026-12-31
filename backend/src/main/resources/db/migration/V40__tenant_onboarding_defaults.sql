-- V40__tenant_onboarding_defaults.sql
-- Phase 11 tenant onboarding defaults.
--
-- No new tables. This migration:
--   1. Seeds the platform default settings that new tenants inherit.
--   2. Backfills a TRIAL subscription on the FREE plan for every existing tenant
--      that does not already have a live subscription.
--   3. Backfills tenant_feature_usage rows for the current period from the
--      plan's feature matrix.
--
-- Both tenant-owned tables force RLS, so the migration switches app.tenant_id
-- per tenant while it runs. Every insert is idempotent.

INSERT INTO polar_sys.sys_app_settings
    (setting_key, setting_value, description, created_by, updated_by)
VALUES
    ('org.default.country', '"IN"'::JSONB, 'Default country ISO code for new tenants', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('org.default.timezone', '"Asia/Kolkata"'::JSONB, 'Default IANA timezone for new tenants', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('org.default.date_format', '"DD-MM-YYYY"'::JSONB, 'Default date format for new tenants', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('org.default.currency', '"INR"'::JSONB, 'Default currency ISO code for new tenants', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('org.default.week_start', '1'::JSONB, 'Default week start (1 = Monday)', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('org.default.financial_year_start_month', '4'::JSONB, 'Default financial year start month', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('org.default.default_working_days', '5'::JSONB, 'Default working days per week', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('subscription.default_plan_code', '"FREE"'::JSONB, 'Plan assigned to a new tenant', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('subscription.trial_days', '14'::JSONB, 'Fallback trial length when the plan does not define one', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

-- ---------------------------------------------------------------------------
-- Backfill: TRIAL subscription on the default plan for existing tenants.
-- ---------------------------------------------------------------------------
DO $$
DECLARE
    tenant_row RECORD;
    plan_row RECORD;
    period_start DATE := CURRENT_DATE;
    period_end DATE;
BEGIN
    SELECT p.plan_id, p.code, p.trial_days
      INTO plan_row
      FROM polar_sys.sys_subscription_plans p
     WHERE p.code = 'FREE' AND p.is_deleted = FALSE;

    IF plan_row.plan_id IS NULL THEN
        RAISE EXCEPTION 'V40 requires the FREE subscription plan seeded by V36';
    END IF;

    period_end := period_start + GREATEST(plan_row.trial_days, 1);

    FOR tenant_row IN
        SELECT t.tenant_id
          FROM polar_tenant.tenant_tenants t
         WHERE t.is_deleted = FALSE
           AND NOT EXISTS (
               SELECT 1
                 FROM polar_tenant.tenant_subscriptions s
                WHERE s.tenant_id = t.tenant_id
                  AND s.subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE')
                  AND s.is_deleted = FALSE
           )
         ORDER BY t.tenant_id
    LOOP
        PERFORM set_config('app.tenant_id', tenant_row.tenant_id::text, true);

        INSERT INTO polar_tenant.tenant_subscriptions
            (tenant_id, plan_id, subscription_status, current_period_start,
             current_period_end, trial_ends_at, created_by, updated_by)
        VALUES
            (tenant_row.tenant_id,
             plan_row.plan_id,
             'TRIAL',
             period_start,
             period_end,
             period_end::timestamp AT TIME ZONE 'UTC',
             '00000000-0000-0000-0000-000000000000',
             '00000000-0000-0000-0000-000000000000');

        INSERT INTO polar_tenant.tenant_feature_usage
            (tenant_id, feature_code, current_value, limit_value, period_start,
             period_end, created_by, updated_by)
        SELECT tenant_row.tenant_id,
               f.feature_code,
               0,
               COALESCE(pf.limit_value, f.default_limit),
               date_trunc('month', period_start)::date,
               (date_trunc('month', period_start) + INTERVAL '1 month - 1 day')::date,
               '00000000-0000-0000-0000-000000000000',
               '00000000-0000-0000-0000-000000000000'
          FROM polar_sys.sys_plan_features pf
          JOIN polar_sys.sys_features f ON f.feature_id = pf.feature_id
         WHERE pf.plan_id = plan_row.plan_id
        ON CONFLICT DO NOTHING;
    END LOOP;

    PERFORM set_config('app.tenant_id', '', true);
END $$;

-- ---------------------------------------------------------------------------
-- Organization profile currency (Phase 11.5): tenants inherit the platform
-- default currency so the profile form can present it as a dropdown.
-- ---------------------------------------------------------------------------
ALTER TABLE polar_org.org_organization_profiles
    ADD COLUMN IF NOT EXISTS currency CHAR(3) NOT NULL DEFAULT 'INR';

ALTER TABLE polar_org.org_organization_profiles
    DROP CONSTRAINT IF EXISTS ck_org_organization_profiles_currency;
ALTER TABLE polar_org.org_organization_profiles
    ADD CONSTRAINT ck_org_organization_profiles_currency CHECK (currency ~ '^[A-Z]{3}$');

DO $$
DECLARE
    default_currency TEXT;
BEGIN
    SELECT setting_value #>> '{}' INTO default_currency
      FROM polar_sys.sys_app_settings
     WHERE setting_key = 'org.default.currency' AND is_deleted = FALSE;

    IF default_currency IS NOT NULL THEN
        UPDATE polar_org.org_organization_profiles
           SET currency = default_currency
         WHERE currency = 'INR';
    END IF;
END $$;

-- ---------------------------------------------------------------------------
-- Backfill: organization profiles that still carry the hardcoded legacy values
-- inherit the platform defaults. Only rows that exactly match the pre-Phase-11
-- defaults are touched, so tenant-customised values are never overwritten.
-- ---------------------------------------------------------------------------
DO $$
DECLARE
    tenant_row RECORD;
    default_country TEXT;
    default_timezone TEXT;
BEGIN
    SELECT setting_value #>> '{}' INTO default_country
      FROM polar_sys.sys_app_settings
     WHERE setting_key = 'org.default.country' AND is_deleted = FALSE;
    SELECT setting_value #>> '{}' INTO default_timezone
      FROM polar_sys.sys_app_settings
     WHERE setting_key = 'org.default.timezone' AND is_deleted = FALSE;

    FOR tenant_row IN
        SELECT tenant_id FROM polar_org.org_organization_profiles
         WHERE is_deleted = FALSE
    LOOP
        PERFORM set_config('app.tenant_id', tenant_row.tenant_id::text, true);

        UPDATE polar_org.org_organization_profiles
           SET country = COALESCE(default_country, country),
               timezone = COALESCE(default_timezone, timezone)
         WHERE tenant_id = tenant_row.tenant_id
           AND country = 'IN'
           AND timezone = 'Asia/Kolkata';
    END LOOP;

    PERFORM set_config('app.tenant_id', '', true);
END $$;
