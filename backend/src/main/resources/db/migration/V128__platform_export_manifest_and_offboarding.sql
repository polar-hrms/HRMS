-- V128__platform_export_manifest_and_offboarding.sql
-- PADM-001 / D11: platform export and offboarding archive become metadata-only
-- manifests; tenant self-export files are stored as a tenant-owned reference;
-- offboarding keeps tenant access during the grace period and a scheduled job
-- suspends the tenant when the grace period ends.

ALTER TABLE polar_sys.sys_files
    DROP CONSTRAINT ck_sys_files_owner_type;

ALTER TABLE polar_sys.sys_files
    ADD CONSTRAINT ck_sys_files_owner_type CHECK (
        owner_type IN (
            'EMPLOYEE_DOCUMENT',
            'TENANT_EXPORT',
            'ORG_LOGO',
            'EMPLOYEE_PHOTO',
            'TENANT_SELF_EXPORT',
            'TENANT_OFFBOARD_MANIFEST'
        )
    );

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
            'OFFBOARDING_GRACE_EXPIRY'
        )
    );
