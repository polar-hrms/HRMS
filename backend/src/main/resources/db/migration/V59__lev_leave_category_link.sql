-- V59__lev_leave_category_link.sql
-- Phase 13 statutory reporting: tenant leave policies reference the global
-- leave category defined in polar_sys.sys_leave_categories (V35).
--
-- Nullable for backward compatibility; V70 backfills existing policies from
-- their leave type code/name. New policies must choose a category in the UI.

ALTER TABLE polar_lev.lev_leave_policies
    ADD COLUMN leave_category_id UUID;

ALTER TABLE polar_lev.lev_leave_policies
    ADD CONSTRAINT fk_lev_leave_policies_category
    FOREIGN KEY (leave_category_id)
    REFERENCES polar_sys.sys_leave_categories (leave_category_id);

CREATE INDEX ix_lev_leave_policies_tenant_category
    ON polar_lev.lev_leave_policies (tenant_id, leave_category_id)
    WHERE is_deleted = FALSE;
