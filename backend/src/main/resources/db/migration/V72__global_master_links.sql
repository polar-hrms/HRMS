-- V72__global_master_links.sql
-- Phase 14: link tenant master rows to the platform global masters.
--
-- Pattern A (copy with provenance) is used for employment types and leave
-- categories: the tenant keeps its own row, and sys_*_id records where the
-- original copy came from. Pattern B (live reference) is used for genders,
-- punch types and profile geography, where the tenant row points directly at
-- the platform record.
--
-- Legacy text columns (gender, document_type, check_in_source, check_out_source)
-- are deliberately retained so existing reports and API clients keep working.

-- ---------------------------------------------------------------------------
-- Pattern A provenance
-- ---------------------------------------------------------------------------
ALTER TABLE polar_org.org_employment_types
    ADD COLUMN sys_employment_type_id UUID;

ALTER TABLE polar_org.org_employment_types
    ADD CONSTRAINT fk_org_employment_types_sys
        FOREIGN KEY (sys_employment_type_id)
        REFERENCES polar_sys.sys_employment_types (employment_type_id);

CREATE UNIQUE INDEX uq_org_employment_types_tenant_sys
    ON polar_org.org_employment_types (tenant_id, sys_employment_type_id)
    WHERE sys_employment_type_id IS NOT NULL AND is_deleted = FALSE;

ALTER TABLE polar_lev.lev_leave_types
    ADD COLUMN sys_leave_category_id UUID;

ALTER TABLE polar_lev.lev_leave_types
    ADD CONSTRAINT fk_lev_leave_types_sys_category
        FOREIGN KEY (sys_leave_category_id)
        REFERENCES polar_sys.sys_leave_categories (leave_category_id);

CREATE UNIQUE INDEX uq_lev_leave_types_tenant_sys
    ON polar_lev.lev_leave_types (tenant_id, sys_leave_category_id)
    WHERE sys_leave_category_id IS NOT NULL AND is_deleted = FALSE;

-- ---------------------------------------------------------------------------
-- Pattern B live links
-- ---------------------------------------------------------------------------
ALTER TABLE polar_emp.emp_employees
    ADD COLUMN gender_id UUID;

ALTER TABLE polar_emp.emp_employees
    ADD CONSTRAINT fk_emp_employees_gender
        FOREIGN KEY (gender_id) REFERENCES polar_sys.sys_genders (gender_id);

CREATE INDEX ix_emp_employees_tenant_gender
    ON polar_emp.emp_employees (tenant_id, gender_id);

ALTER TABLE polar_att.att_records
    ALTER COLUMN check_in_source  TYPE VARCHAR(40),
    ALTER COLUMN check_out_source TYPE VARCHAR(40),
    ADD COLUMN check_in_punch_type_id  UUID,
    ADD COLUMN check_out_punch_type_id UUID;

ALTER TABLE polar_att.att_records
    ADD CONSTRAINT fk_att_records_check_in_punch_type
        FOREIGN KEY (check_in_punch_type_id)
        REFERENCES polar_sys.sys_punch_types (punch_type_id),
    ADD CONSTRAINT fk_att_records_check_out_punch_type
        FOREIGN KEY (check_out_punch_type_id)
        REFERENCES polar_sys.sys_punch_types (punch_type_id);

CREATE INDEX ix_att_records_tenant_check_in_punch
    ON polar_att.att_records (tenant_id, check_in_punch_type_id);
CREATE INDEX ix_att_records_tenant_check_out_punch
    ON polar_att.att_records (tenant_id, check_out_punch_type_id);

ALTER TABLE polar_org.org_organization_profiles
    ADD COLUMN country_id UUID,
    ADD COLUMN state_id   UUID,
    ADD COLUMN city_id    UUID;

ALTER TABLE polar_org.org_organization_profiles
    ADD CONSTRAINT fk_org_profiles_country
        FOREIGN KEY (country_id) REFERENCES polar_sys.sys_countries (country_id),
    ADD CONSTRAINT fk_org_profiles_state
        FOREIGN KEY (state_id) REFERENCES polar_sys.sys_states (state_id),
    ADD CONSTRAINT fk_org_profiles_city
        FOREIGN KEY (city_id) REFERENCES polar_sys.sys_cities (city_id);

-- The FK becomes authoritative; keep only the timestamp/source null-pair rules
-- so a status/timestamp mismatch is still rejected.
ALTER TABLE polar_att.att_records
    DROP CONSTRAINT ck_att_records_check_in_source,
    DROP CONSTRAINT ck_att_records_check_out_source;

ALTER TABLE polar_att.att_records
    ADD CONSTRAINT ck_att_records_check_in_source_pair CHECK (
        (check_in_at IS NULL AND check_in_source IS NULL)
        OR (check_in_at IS NOT NULL AND check_in_source IS NOT NULL)
    ),
    ADD CONSTRAINT ck_att_records_check_out_source_pair CHECK (
        (check_out_at IS NULL AND check_out_source IS NULL)
        OR (check_out_at IS NOT NULL AND check_out_source IS NOT NULL)
    );

-- ---------------------------------------------------------------------------
-- Platform master adjustments
-- ---------------------------------------------------------------------------
-- Existing employees can already carry the legacy OTHER value; give it a
-- corresponding platform row so the new FK can represent it.
INSERT INTO polar_sys.sys_genders
    (code, name, sort_order, created_by, updated_by)
VALUES
    ('OTHER', 'Other', 45,
     '00000000-0000-0000-0000-000000000000',
     '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

-- Starter entitlements used by tenant provisioning. NULL + FALSE means the
-- category is copied as a type only, with no default policy.
ALTER TABLE polar_sys.sys_leave_categories
    ADD COLUMN default_entitlement_days NUMERIC(5,2),
    ADD COLUMN seed_default_policy     BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE polar_sys.sys_leave_categories
SET default_entitlement_days = v.days,
    seed_default_policy      = TRUE
FROM (VALUES
    ('EARNED',      18.00),
    ('SICK',        12.00),
    ('CASUAL',      12.00),
    ('MATERNITY',  182.00),
    ('PATERNITY',   15.00),
    ('BEREAVEMENT',  5.00),
    ('MARRIAGE',     5.00),
    ('STUDY',       10.00)
) AS v(code, days)
WHERE sys_leave_categories.code = v.code;

UPDATE polar_sys.sys_leave_categories
SET default_entitlement_days = NULL,
    seed_default_policy      = FALSE
WHERE code IN ('COMPENSATORY', 'UNPAID');

ALTER TABLE polar_sys.sys_leave_categories
    ADD CONSTRAINT ck_sys_leave_categories_default_entitlement CHECK (
        seed_default_policy = FALSE
        OR (default_entitlement_days IS NOT NULL
            AND default_entitlement_days > 0
            AND default_entitlement_days <= 365)
    );
