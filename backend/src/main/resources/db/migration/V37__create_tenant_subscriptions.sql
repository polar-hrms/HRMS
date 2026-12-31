-- V37__create_tenant_subscriptions.sql
-- Phase 11 tenant-owned subscription and usage tables.
--
-- These ARE tenant-owned: RLS is ENABLED and FORCED and every row carries
-- tenant_id. The plan catalog they reference (polar_sys) is global and is not
-- RLS-protected.

CREATE TABLE polar_tenant.tenant_subscriptions (
    subscription_id     UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id           UUID        NOT NULL,
    plan_id             UUID        NOT NULL,
    subscription_status VARCHAR(20) NOT NULL DEFAULT 'TRIAL',
    current_period_start DATE       NOT NULL,
    current_period_end   DATE       NOT NULL,
    trial_ends_at       TIMESTAMPTZ,
    payment_ref         VARCHAR(120),
    cancelled_at        TIMESTAMPTZ,
    status              SMALLINT    NOT NULL DEFAULT 1,
    is_active           BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted          BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by          UUID        NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by          UUID        NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by          UUID,
    deleted_at          TIMESTAMPTZ,
    row_version         BIGINT      NOT NULL DEFAULT 1,
    remarks             TEXT,
    CONSTRAINT pk_tenant_subscriptions PRIMARY KEY (subscription_id),
    CONSTRAINT uq_tenant_subscriptions_tenant_sub UNIQUE (tenant_id, subscription_id),
    CONSTRAINT fk_tenant_subscriptions_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_tenant_subscriptions_plan FOREIGN KEY (plan_id)
        REFERENCES polar_sys.sys_subscription_plans (plan_id),
    CONSTRAINT ck_tenant_subscriptions_lifecycle CHECK (
        subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'CANCELLED')
    ),
    CONSTRAINT ck_tenant_subscriptions_period CHECK (current_period_end >= current_period_start),
    CONSTRAINT ck_tenant_subscriptions_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_tenant_subscriptions_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_tenant_subscriptions_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_tenant_subscriptions_row_version CHECK (row_version >= 1)
);

-- A tenant has at most one live subscription at any time.
CREATE UNIQUE INDEX uq_tenant_subscriptions_live
    ON polar_tenant.tenant_subscriptions (tenant_id)
    WHERE subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE') AND is_deleted = FALSE;

CREATE INDEX idx_tenant_subscriptions_tenant_id
    ON polar_tenant.tenant_subscriptions (tenant_id);

CREATE TABLE polar_tenant.tenant_feature_usage (
    usage_id       UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID        NOT NULL,
    feature_code   VARCHAR(60) NOT NULL,
    current_value  BIGINT      NOT NULL DEFAULT 0,
    limit_value    BIGINT,
    period_start   DATE        NOT NULL,
    period_end     DATE        NOT NULL,
    status         SMALLINT    NOT NULL DEFAULT 1,
    is_active      BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted     BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by     UUID        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by     UUID        NOT NULL,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by     UUID,
    deleted_at     TIMESTAMPTZ,
    row_version    BIGINT      NOT NULL DEFAULT 1,
    remarks        TEXT,
    CONSTRAINT pk_tenant_feature_usage PRIMARY KEY (usage_id),
    CONSTRAINT fk_tenant_feature_usage_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT ck_tenant_feature_usage_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_tenant_feature_usage_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_tenant_feature_usage_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_tenant_feature_usage_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_tenant_feature_usage_values CHECK (
        current_value >= 0 AND (limit_value IS NULL OR limit_value >= 0)
    ),
    CONSTRAINT ck_tenant_feature_usage_period CHECK (period_end >= period_start),
    CONSTRAINT ck_tenant_feature_usage_feature_format CHECK (feature_code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_tenant_feature_usage_period
    ON polar_tenant.tenant_feature_usage (tenant_id, feature_code, period_start)
    WHERE is_deleted = FALSE;
CREATE INDEX idx_tenant_feature_usage_tenant_id
    ON polar_tenant.tenant_feature_usage (tenant_id);

-- ---------------------------------------------------------------------------
-- Row-Level Security (tenant-owned tables)
-- ---------------------------------------------------------------------------
ALTER TABLE polar_tenant.tenant_subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_tenant.tenant_subscriptions FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_subscriptions_tenant_policy ON polar_tenant.tenant_subscriptions
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_tenant.tenant_feature_usage ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_tenant.tenant_feature_usage FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_feature_usage_tenant_policy ON polar_tenant.tenant_feature_usage
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
