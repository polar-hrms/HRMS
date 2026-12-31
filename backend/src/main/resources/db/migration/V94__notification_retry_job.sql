-- V94__notification_retry_job.sql
-- WF-NOTIF-003: register the workflow email retry job.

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
            'MISSING_PUNCH_DETECTION',
            'NOTIFICATION_RETRY'
        )
    );
