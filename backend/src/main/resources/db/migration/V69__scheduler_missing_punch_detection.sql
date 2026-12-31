-- V69__scheduler_missing_punch_detection.sql
-- Phase 13 daily missing punch detection.
--
-- The job scans the previous day's attendance for employees with an expected
-- shift but missing in/out punches. Attendance is already indexed by tenant and
-- date; this partial index narrows the scan to rows that can be missing a punch.

CREATE INDEX ix_att_records_tenant_date_missing_candidate
    ON polar_att.att_records (tenant_id, attendance_date)
    WHERE is_deleted = FALSE
      AND expected_start_at IS NOT NULL
      AND expected_end_at IS NOT NULL;

-- MISSING_PUNCH_DETECTION is registered in sys_job_runs by V67.
