-- V67__scheduler_leave_carry_forward.sql
-- Phase 13 annual leave carry-forward and expiry job.
--
-- The job runs once per year per tenant. last_carry_forward_run_at makes it
-- idempotent; the existing ledger vocabulary already provides
-- CARRY_FORWARD_IN, CARRY_FORWARD_OUT and EXPIRY entry types.

ALTER TABLE polar_lev.lev_leave_policies
    ADD COLUMN last_carry_forward_run_at TIMESTAMPTZ;

ALTER TABLE polar_sys.sys_job_runs
    DROP CONSTRAINT ck_sys_job_runs_job_name;
ALTER TABLE polar_sys.sys_job_runs
    ADD CONSTRAINT ck_sys_job_runs_job_name CHECK (
        job_name IN (
            'AUTO_ABSENT_MARKER',
            'LEAVE_ACCRUAL',
            'AUDIT_RETENTION',
            'LEAVE_CARRY_FORWARD',
            'OVERTIME_CALCULATION',
            'MISSING_PUNCH_DETECTION'
        )
    );
