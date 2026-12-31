-- V66__create_lev_maternity_paternity.sql
-- Phase 13 statutory maternity/paternity entitlement.
--
-- Separate from the general leave policy because statutory entitlements carry
-- their own eligibility window, salary percentage and medical-certificate
-- requirement. Values are tenant-configured; the application deliberately
-- ships no statutory default that could be mistaken for legal advice.

CREATE TABLE polar_lev.lev_maternity_paternity_policies (
    statutory_policy_id        UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                  UUID         NOT NULL,
    leave_type_id              UUID         NOT NULL,
    max_weeks                  INT          NOT NULL,
    eligibility_months         INT          NOT NULL DEFAULT 0,
    salary_percent             NUMERIC(5,2) NOT NULL DEFAULT 100.00,
    requires_medical_certificate BOOLEAN    NOT NULL DEFAULT TRUE,
    pre_delivery_weeks         INT          NOT NULL DEFAULT 0,
    post_delivery_weeks        INT          NOT NULL DEFAULT 0,
    status                     SMALLINT     NOT NULL DEFAULT 1,
    is_active                  BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                 BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                 UUID         NOT NULL,
    created_at                 TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                 UUID         NOT NULL,
    updated_at                 TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                 UUID,
    deleted_at                 TIMESTAMPTZ,
    row_version                BIGINT       NOT NULL DEFAULT 1,
    remarks                    TEXT,
    CONSTRAINT pk_lev_maternity_paternity_policies PRIMARY KEY (statutory_policy_id),
    CONSTRAINT ck_lev_maternity_paternity_policies_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_maternity_paternity_policies_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_maternity_paternity_policies_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_maternity_paternity_policies_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_lev_maternity_paternity_policies_weeks CHECK (
        max_weeks BETWEEN 1 AND 104
    ),
    CONSTRAINT ck_lev_maternity_paternity_policies_split CHECK (
        pre_delivery_weeks >= 0
        AND post_delivery_weeks >= 0
        AND pre_delivery_weeks + post_delivery_weeks <= max_weeks
    ),
    CONSTRAINT ck_lev_maternity_paternity_policies_eligibility CHECK (
        eligibility_months BETWEEN 0 AND 120
    ),
    CONSTRAINT ck_lev_maternity_paternity_policies_percent CHECK (
        salary_percent > 0 AND salary_percent <= 100
    ),
    CONSTRAINT fk_lev_maternity_paternity_policies_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_maternity_paternity_policies_type
        FOREIGN KEY (tenant_id, leave_type_id)
        REFERENCES polar_lev.lev_leave_types (tenant_id, leave_type_id),
    CONSTRAINT uq_lev_maternity_paternity_policies_tenant_policy
        UNIQUE (tenant_id, statutory_policy_id)
);

CREATE UNIQUE INDEX uq_lev_maternity_paternity_policies_tenant_type
    ON polar_lev.lev_maternity_paternity_policies (tenant_id, leave_type_id)
    WHERE is_deleted = FALSE AND is_active = TRUE;

ALTER TABLE polar_lev.lev_maternity_paternity_policies ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_maternity_paternity_policies FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_maternity_paternity_policies_tenant_policy
    ON polar_lev.lev_maternity_paternity_policies
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_lev.lev_maternity_paternity_policies TO polar_runtime;
