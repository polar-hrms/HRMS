-- Stage 3 (G-05/G-15): register the 15-minute billing reconcile job in the
-- scheduled job name allowlist as a strict superset of V137.
ALTER TABLE polar_sys.sys_job_runs
    DROP CONSTRAINT ck_sys_job_runs_job_name;
ALTER TABLE polar_sys.sys_job_runs
    ADD CONSTRAINT ck_sys_job_runs_job_name CHECK (
        job_name IN (
            'AUTO_ABSENT_MARKER',
            'LEAVE_ACCRUAL',
            'AUDIT_RETENTION',
            'DATA_RETENTION',
            'BREACH_DEADLINE_REMINDER',
            'LEAVE_CARRY_FORWARD',
            'OVERTIME_CALCULATION',
            'MISSING_PUNCH_DETECTION',
            'NOTIFICATION_RETRY',
            'DOCUMENT_EXPIRY_ALERTS',
            'LEAVE_ESCALATION_SCAN',
            'REPORT_SCHEDULE_RUN',
            'OFFBOARDING_GRACE_EXPIRY',
            'SUBSCRIPTION_TRIAL_REMINDER',
            'BILLING_RECONCILE'
        )
    );
