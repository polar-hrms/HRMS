-- GAP-M3-04: holiday calendars may target a branch, a state, an
-- establishment type and/or a work location. Nullable scope columns all NULL
-- represent a tenant-wide holiday.
ALTER TABLE polar_att.att_holidays
    ADD COLUMN applicable_branch_id UUID,
    ADD COLUMN applicable_state_id UUID,
    ADD COLUMN applicable_state VARCHAR(100),
    ADD COLUMN applicable_establishment_type_id UUID;

ALTER TABLE polar_att.att_holidays
    ADD CONSTRAINT fk_att_holidays_branch
        FOREIGN KEY (tenant_id, applicable_branch_id)
        REFERENCES polar_org.org_branches (tenant_id, branch_id),
    ADD CONSTRAINT fk_att_holidays_establishment_type
        FOREIGN KEY (tenant_id, applicable_establishment_type_id)
        REFERENCES polar_org.org_establishment_types (tenant_id, establishment_type_id);

DROP INDEX IF EXISTS polar_att.uq_att_holidays_tenant_date_location;

CREATE UNIQUE INDEX uq_att_holidays_tenant_date_scope
    ON polar_att.att_holidays (
        tenant_id,
        holiday_date,
        applicable_work_location_id,
        applicable_branch_id,
        applicable_state_id,
        applicable_state,
        applicable_establishment_type_id)
    NULLS NOT DISTINCT
    WHERE is_deleted = FALSE;

CREATE INDEX ix_att_holidays_tenant_branch_date
    ON polar_att.att_holidays (tenant_id, applicable_branch_id, holiday_date)
    WHERE applicable_branch_id IS NOT NULL AND is_deleted = FALSE;

CREATE INDEX ix_att_holidays_tenant_state_date
    ON polar_att.att_holidays (tenant_id, applicable_state, holiday_date)
    WHERE applicable_state IS NOT NULL AND is_deleted = FALSE;
