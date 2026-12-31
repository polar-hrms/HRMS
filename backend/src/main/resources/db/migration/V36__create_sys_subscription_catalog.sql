-- V36__create_sys_subscription_catalog.sql
-- Phase 11 subscription plan and feature catalog. PLATFORM-owned; NO RLS.
--
-- A plan-feature limit of NULL means "unlimited" for that plan/feature pair.
-- Feature.default_limit is the fallback used when a plan does not override it.

CREATE TABLE polar_sys.sys_features (
    feature_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
    feature_code   VARCHAR(60)  NOT NULL,
    name           VARCHAR(120) NOT NULL,
    description    VARCHAR(255),
    default_limit  BIGINT,
    is_metered     BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order     INTEGER      NOT NULL DEFAULT 0,
    status         SMALLINT     NOT NULL DEFAULT 1,
    is_active      BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by     UUID         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by     UUID         NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by     UUID,
    deleted_at     TIMESTAMPTZ,
    row_version    BIGINT       NOT NULL DEFAULT 1,
    remarks        TEXT,
    CONSTRAINT pk_sys_features PRIMARY KEY (feature_id),
    CONSTRAINT ck_sys_features_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_features_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_features_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_features_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_features_code_format CHECK (feature_code ~ '^[A-Z0-9_]+$'),
    CONSTRAINT ck_sys_features_default_limit CHECK (default_limit IS NULL OR default_limit >= 0)
);

CREATE UNIQUE INDEX uq_sys_features_code ON polar_sys.sys_features (feature_code);

CREATE TABLE polar_sys.sys_subscription_plans (
    plan_id         UUID         NOT NULL DEFAULT gen_random_uuid(),
    code            VARCHAR(40)  NOT NULL,
    name            VARCHAR(120) NOT NULL,
    description     VARCHAR(500),
    monthly_price   NUMERIC(12, 2) NOT NULL DEFAULT 0,
    annual_price    NUMERIC(12, 2) NOT NULL DEFAULT 0,
    currency_code   CHAR(3)      NOT NULL DEFAULT 'INR',
    trial_days      INTEGER      NOT NULL DEFAULT 14,
    sort_order      INTEGER      NOT NULL DEFAULT 0,
    is_public       BOOLEAN      NOT NULL DEFAULT TRUE,
    status          SMALLINT     NOT NULL DEFAULT 1,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by      UUID         NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by      UUID,
    deleted_at      TIMESTAMPTZ,
    row_version     BIGINT       NOT NULL DEFAULT 1,
    remarks         TEXT,
    CONSTRAINT pk_sys_subscription_plans PRIMARY KEY (plan_id),
    CONSTRAINT fk_sys_subscription_plans_currency FOREIGN KEY (currency_code)
        REFERENCES polar_sys.sys_currencies (iso_code),
    CONSTRAINT ck_sys_subscription_plans_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_subscription_plans_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_subscription_plans_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_subscription_plans_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_subscription_plans_code_format CHECK (code ~ '^[A-Z0-9_]+$'),
    CONSTRAINT ck_sys_subscription_plans_prices CHECK (monthly_price >= 0 AND annual_price >= 0),
    CONSTRAINT ck_sys_subscription_plans_trial_days CHECK (trial_days BETWEEN 0 AND 365)
);

CREATE UNIQUE INDEX uq_sys_subscription_plans_code ON polar_sys.sys_subscription_plans (code);

CREATE TABLE polar_sys.sys_plan_features (
    plan_id      UUID   NOT NULL,
    feature_id   UUID   NOT NULL,
    limit_value  BIGINT,
    created_by   UUID   NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by   UUID   NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_sys_plan_features PRIMARY KEY (plan_id, feature_id),
    CONSTRAINT fk_sys_plan_features_plan FOREIGN KEY (plan_id)
        REFERENCES polar_sys.sys_subscription_plans (plan_id) ON DELETE CASCADE,
    CONSTRAINT fk_sys_plan_features_feature FOREIGN KEY (feature_id)
        REFERENCES polar_sys.sys_features (feature_id) ON DELETE CASCADE,
    CONSTRAINT ck_sys_plan_features_limit CHECK (limit_value IS NULL OR limit_value >= 0)
);

-- ---------------------------------------------------------------------------
-- Seeds
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_features
    (feature_code, name, description, default_limit, is_metered, sort_order, created_by, updated_by)
VALUES
    ('MAX_EMPLOYEES', 'Maximum employees', 'Active employee records allowed for the tenant', 25, FALSE, 10, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('MAX_BRANCHES', 'Maximum branches', 'Branches or work locations allowed for the tenant', 1, FALSE, 20, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('API_ACCESS', 'API access', 'Programmatic access to the platform API', 0, FALSE, 30, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ADVANCED_REPORTS', 'Advanced reports', 'Advanced analytics and scheduled reports', 0, FALSE, 40, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('API_CALLS_PER_MONTH', 'API calls per month', 'Metered monthly API call allowance', 1000, TRUE, 50, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_subscription_plans
    (code, name, description, monthly_price, annual_price, currency_code, trial_days, sort_order, created_by, updated_by)
VALUES
    ('FREE', 'Free', 'Core HR for a single small team', 0, 0, 'INR', 14, 10, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('STARTER', 'Starter', 'Growing teams that need more capacity', 1499, 14990, 'INR', 14, 20, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('PROFESSIONAL', 'Professional', 'Multi-branch organizations with API access', 3999, 39990, 'INR', 14, 30, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ENTERPRISE', 'Enterprise', 'Unlimited scale with advanced reporting', 9999, 99990, 'INR', 30, 40, '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_plan_features (plan_id, feature_id, limit_value, created_by, updated_by)
SELECT p.plan_id, f.feature_id, m.limit_value,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM (VALUES
    ('FREE', 'MAX_EMPLOYEES', 25::BIGINT),
    ('FREE', 'MAX_BRANCHES', 1::BIGINT),
    ('FREE', 'API_ACCESS', 0::BIGINT),
    ('FREE', 'ADVANCED_REPORTS', 0::BIGINT),
    ('FREE', 'API_CALLS_PER_MONTH', 1000::BIGINT),
    ('STARTER', 'MAX_EMPLOYEES', 100::BIGINT),
    ('STARTER', 'MAX_BRANCHES', 3::BIGINT),
    ('STARTER', 'API_ACCESS', 0::BIGINT),
    ('STARTER', 'ADVANCED_REPORTS', 0::BIGINT),
    ('STARTER', 'API_CALLS_PER_MONTH', 10000::BIGINT),
    ('PROFESSIONAL', 'MAX_EMPLOYEES', 500::BIGINT),
    ('PROFESSIONAL', 'MAX_BRANCHES', 15::BIGINT),
    ('PROFESSIONAL', 'API_ACCESS', 1::BIGINT),
    ('PROFESSIONAL', 'ADVANCED_REPORTS', 1::BIGINT),
    ('PROFESSIONAL', 'API_CALLS_PER_MONTH', 100000::BIGINT),
    ('ENTERPRISE', 'MAX_EMPLOYEES', NULL::BIGINT),
    ('ENTERPRISE', 'MAX_BRANCHES', NULL::BIGINT),
    ('ENTERPRISE', 'API_ACCESS', 1::BIGINT),
    ('ENTERPRISE', 'ADVANCED_REPORTS', 1::BIGINT),
    ('ENTERPRISE', 'API_CALLS_PER_MONTH', NULL::BIGINT)
) AS m(plan_code, feature_code, limit_value)
JOIN polar_sys.sys_subscription_plans p ON p.code = m.plan_code
JOIN polar_sys.sys_features f ON f.feature_code = m.feature_code
ON CONFLICT DO NOTHING;
