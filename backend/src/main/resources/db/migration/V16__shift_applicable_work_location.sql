-- V16__shift_applicable_work_location.sql
-- Phase 5 recheck: record the single work location a shift applies to.
--
-- NULL means the shift applies to every work location in the tenant. The
-- tenant-leading composite foreign key keeps the referenced location inside
-- the same tenant boundary, matching the other Phase 5 relationships. The
-- partial index supports the shift-list location filter without indexing the
-- common "all locations" rows.

ALTER TABLE polar_shift.shift_shifts
    ADD COLUMN applicable_work_location_id UUID;

ALTER TABLE polar_shift.shift_shifts
    ADD CONSTRAINT fk_shift_shifts_applicable_work_location
    FOREIGN KEY (tenant_id, applicable_work_location_id)
    REFERENCES polar_org.org_work_locations (tenant_id, work_location_id);

CREATE INDEX ix_shift_shifts_tenant_applicable_location
    ON polar_shift.shift_shifts (tenant_id, applicable_work_location_id)
    WHERE applicable_work_location_id IS NOT NULL AND is_deleted = FALSE;
