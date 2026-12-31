-- V68__scheduler_overtime_calculation.sql
-- Phase 13 daily overtime calculation and compensatory-off accrual.
--
-- The job reads completed attendance for the tenant-local previous day. This
-- covering index keeps the scan tenant-scoped and date-bounded.

CREATE INDEX ix_att_records_tenant_date_closed
    ON polar_att.att_records (tenant_id, attendance_date)
    WHERE is_deleted = FALSE AND check_out_at IS NOT NULL;

-- Job execution is registered in sys_job_runs by V67. No schema change beyond
-- this index is required; OVERTIME_CALCULATION writes att_overtime_entries in
-- PENDING and posts COMP_OFF accruals through the leave ledger.
