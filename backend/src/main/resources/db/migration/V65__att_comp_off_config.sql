-- V65__att_comp_off_config.sql
-- Phase 13 compensatory off auto-generation.
--
-- OvertimeCalculationJob scans attendance on a holiday or weekly off where the
-- employee actually worked at least comp_off_min_worked_minutes, then posts a
-- COMP_OFF ACCRUAL ledger entry for the tenant's COMPENSATORY leave type. The
-- entry expires after comp_off_expiry_days.

ALTER TABLE polar_att.att_policies
    ADD COLUMN comp_off_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN comp_off_expiry_days INT NOT NULL DEFAULT 90,
    ADD COLUMN comp_off_requires_approval BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN comp_off_min_worked_minutes INT NOT NULL DEFAULT 240;

ALTER TABLE polar_att.att_policies
    ADD CONSTRAINT ck_att_policies_comp_off_expiry CHECK (
        comp_off_expiry_days BETWEEN 0 AND 365
    ),
    ADD CONSTRAINT ck_att_policies_comp_off_minutes CHECK (
        comp_off_min_worked_minutes BETWEEN 1 AND 1440
    );
