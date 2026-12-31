-- V64__shift_department_allocation.sql
-- Phase 13 department-wise shift allocation.
--
-- A shift may be restricted to one department in addition to (AND with) an
-- optional work location. NULL means no department restriction, preserving
-- every existing shift.

ALTER TABLE polar_shift.shift_shifts
    ADD COLUMN applicable_department_id UUID;

ALTER TABLE polar_shift.shift_shifts
    ADD CONSTRAINT fk_shift_shifts_department
    FOREIGN KEY (tenant_id, applicable_department_id)
    REFERENCES polar_org.org_departments (tenant_id, department_id);

CREATE INDEX ix_shift_shifts_tenant_department
    ON polar_shift.shift_shifts (tenant_id, applicable_department_id)
    WHERE applicable_department_id IS NOT NULL AND is_deleted = FALSE;
