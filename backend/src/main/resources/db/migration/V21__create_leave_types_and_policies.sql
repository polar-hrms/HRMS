-- V21__create_leave_types_and_policies.sql
-- Phase 7 leave configuration schema.
--
-- polar_lev is created in V1 and must not be recreated here.
--
-- Tenant-owned tables (RLS policies are created in V23):
--   lev_leave_types
--   lev_leave_policies
--
-- Leave types are the tenant's configurable categories (Casual, Sick, ...).
-- Leave policies attach an entitlement and eligibility rules to a type. A
-- policy with a NULL applicable_work_location_id applies to every location;
-- a non-NULL value narrows the policy to one work location. Phase 7 stores
-- accrual/carry-forward configuration but does not execute it (D-44).
--
-- RLS is deliberately enabled in V23 so the whole leave schema is guarded by
-- one reviewable migration.

CREATE TABLE polar_lev.lev_leave_types (
    leave_type_id    UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    leave_type_code  VARCHAR(40)  NOT NULL,
    leave_type_name  VARCHAR(100) NOT NULL,
    is_paid          BOOLEAN      NOT NULL DEFAULT TRUE,
    description      TEXT,
    status           SMALLINT     NOT NULL DEFAULT 1,
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by       UUID         NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by       UUID         NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by       UUID,
    deleted_at       TIMESTAMPTZ,
    row_version      BIGINT       NOT NULL DEFAULT 1,
    remarks          TEXT,
    CONSTRAINT pk_lev_leave_types PRIMARY KEY (leave_type_id),
    CONSTRAINT ck_lev_leave_types_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_leave_types_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_leave_types_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_types_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_lev_leave_types_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    -- Parent side of the composite foreign keys from policies, requests,
    -- balances, and the ledger.
    CONSTRAINT uq_lev_leave_types_tenant_type UNIQUE (tenant_id, leave_type_id)
);

CREATE UNIQUE INDEX uq_lev_leave_types_tenant_code
    ON polar_lev.lev_leave_types (tenant_id, leave_type_code)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_lev_leave_types_tenant_active
    ON polar_lev.lev_leave_types (tenant_id, is_active, is_deleted);

CREATE TABLE polar_lev.lev_leave_policies (
    leave_policy_id               UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                     UUID         NOT NULL,
    leave_type_id                 UUID         NOT NULL,
    annual_entitlement_days       NUMERIC(5,2) NOT NULL,
    accrual_frequency             VARCHAR(20)  NOT NULL DEFAULT 'NONE',
    carry_forward_enabled         BOOLEAN      NOT NULL DEFAULT FALSE,
    max_carry_forward_days        NUMERIC(5,2),
    max_consecutive_days          INT,
    half_day_allowed              BOOLEAN      NOT NULL DEFAULT TRUE,
    allows_negative_balance       BOOLEAN      NOT NULL DEFAULT FALSE,
    requires_manager_approval     BOOLEAN      NOT NULL DEFAULT TRUE,
    requires_hr_final_approval    BOOLEAN      NOT NULL DEFAULT FALSE,
    applicable_work_location_id   UUID,
    effective_from                DATE         NOT NULL,
    effective_to                  DATE,
    status                        SMALLINT     NOT NULL DEFAULT 1,
    is_active                     BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                    UUID         NOT NULL,
    created_at                    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                    UUID         NOT NULL,
    updated_at                    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                    UUID,
    deleted_at                    TIMESTAMPTZ,
    row_version                   BIGINT       NOT NULL DEFAULT 1,
    remarks                       TEXT,
    CONSTRAINT pk_lev_leave_policies PRIMARY KEY (leave_policy_id),
    CONSTRAINT ck_lev_leave_policies_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_leave_policies_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_leave_policies_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_policies_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_lev_leave_policies_entitlement CHECK (
        annual_entitlement_days > 0 AND annual_entitlement_days <= 365
    ),
    CONSTRAINT ck_lev_leave_policies_accrual CHECK (
        accrual_frequency IN ('NONE', 'MONTHLY', 'QUARTERLY', 'YEARLY')
    ),
    CONSTRAINT ck_lev_leave_policies_carry_forward CHECK (
        carry_forward_enabled = FALSE OR max_carry_forward_days IS NOT NULL
    ),
    CONSTRAINT ck_lev_leave_policies_carry_forward_days CHECK (
        max_carry_forward_days IS NULL OR max_carry_forward_days >= 0
    ),
    CONSTRAINT ck_lev_leave_policies_max_consecutive CHECK (
        max_consecutive_days IS NULL OR max_consecutive_days > 0
    ),
    CONSTRAINT ck_lev_leave_policies_effective_dates CHECK (
        effective_to IS NULL OR effective_to >= effective_from
    ),
    CONSTRAINT fk_lev_leave_policies_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_policies_type
        FOREIGN KEY (tenant_id, leave_type_id)
        REFERENCES polar_lev.lev_leave_types (tenant_id, leave_type_id),
    CONSTRAINT fk_lev_leave_policies_work_location
        FOREIGN KEY (tenant_id, applicable_work_location_id)
        REFERENCES polar_org.org_work_locations (tenant_id, work_location_id)
);

-- One active policy per tenant, type, and location scope. NULLS NOT DISTINCT
-- is supported on PostgreSQL 17 and treats the tenant-wide scope as a value,
-- so two active tenant-wide policies for the same type conflict.
CREATE UNIQUE INDEX uq_lev_leave_policies_tenant_type_location_active
    ON polar_lev.lev_leave_policies
        (tenant_id, leave_type_id, applicable_work_location_id)
    NULLS NOT DISTINCT
    WHERE is_deleted = FALSE AND is_active = TRUE;

CREATE INDEX ix_lev_leave_policies_tenant_type
    ON polar_lev.lev_leave_policies
        (tenant_id, leave_type_id, is_active, is_deleted);

CREATE INDEX ix_lev_leave_policies_tenant_location
    ON polar_lev.lev_leave_policies
        (tenant_id, applicable_work_location_id, effective_from DESC)
    WHERE is_deleted = FALSE;
