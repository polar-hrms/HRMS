-- V26__scheduled_jobs_and_attendance_policy.sql
-- Phase 9 scheduled jobs infrastructure.
--
-- polar_sys.sys_job_runs records one row per tenant per job execution.
-- tenant_id is NULL only for platform jobs; both Phase 9 jobs are tenant jobs.
--
-- Finished runs are immutable. The trigger permits exactly one transition out
-- of RUNNING (to COMPLETED, FAILED or SKIPPED) and rejects DELETE. Updates to
-- identity columns are also rejected.

CREATE TABLE polar_sys.sys_job_runs (
    job_run_id      UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID,
    job_name        VARCHAR(80)  NOT NULL,
    started_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at     TIMESTAMPTZ,
    status          VARCHAR(20)  NOT NULL DEFAULT 'RUNNING',
    processed_count INT          NOT NULL DEFAULT 0,
    error_message   TEXT,
    created_by      UUID         NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version     BIGINT       NOT NULL DEFAULT 1,
    remarks         TEXT,
    CONSTRAINT pk_sys_job_runs PRIMARY KEY (job_run_id),
    CONSTRAINT ck_sys_job_runs_job_name CHECK (
        job_name IN ('AUTO_ABSENT_MARKER', 'LEAVE_ACCRUAL')
    ),
    CONSTRAINT ck_sys_job_runs_status CHECK (
        status IN ('RUNNING', 'COMPLETED', 'FAILED', 'SKIPPED')
    ),
    CONSTRAINT ck_sys_job_runs_processed CHECK (processed_count >= 0),
    CONSTRAINT ck_sys_job_runs_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_job_runs_finished CHECK (
        (status = 'RUNNING' AND finished_at IS NULL)
        OR (status <> 'RUNNING' AND finished_at IS NOT NULL)
    ),
    CONSTRAINT fk_sys_job_runs_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

CREATE OR REPLACE FUNCTION polar_sys.fn_sys_job_runs_transition_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'polar_sys.sys_job_runs is append-only after creation; DELETE is not permitted'
            USING ERRCODE = 'restrict_violation';
    END IF;

    IF OLD.status <> 'RUNNING' THEN
        RAISE EXCEPTION 'polar_sys.sys_job_runs is immutable once terminal (current status %)', OLD.status
            USING ERRCODE = 'restrict_violation';
    END IF;

    IF NEW.status NOT IN ('COMPLETED', 'FAILED', 'SKIPPED') THEN
        RAISE EXCEPTION 'polar_sys.sys_job_runs may only transition RUNNING -> COMPLETED/FAILED/SKIPPED'
            USING ERRCODE = 'restrict_violation';
    END IF;

    IF NEW.job_run_id <> OLD.job_run_id
        OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id
        OR NEW.job_name <> OLD.job_name
        OR NEW.started_at <> OLD.started_at
        OR NEW.created_at <> OLD.created_at
        OR NEW.created_by <> OLD.created_by THEN
        RAISE EXCEPTION 'polar_sys.sys_job_runs identity columns are immutable'
            USING ERRCODE = 'restrict_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_sys_job_runs_transition_only
    BEFORE UPDATE OR DELETE ON polar_sys.sys_job_runs
    FOR EACH ROW
    EXECUTE FUNCTION polar_sys.fn_sys_job_runs_transition_only();

CREATE INDEX ix_sys_job_runs_tenant_started
    ON polar_sys.sys_job_runs (tenant_id, started_at DESC);

CREATE INDEX ix_sys_job_runs_job_started
    ON polar_sys.sys_job_runs (job_name, started_at DESC);

-- ---------------------------------------------------------------------------
-- Attendance policy: restore the auto-absent window dropped in Phase 6.
-- ---------------------------------------------------------------------------
-- Phase 6 deliberately omitted this field because no scheduled job consumed
-- it. Phase 9's AutoAbsentJob needs a policy-configurable overdue window.

ALTER TABLE polar_att.att_policies
    ADD COLUMN auto_absent_window_hours INT NOT NULL DEFAULT 48;

ALTER TABLE polar_att.att_policies
    ADD CONSTRAINT ck_att_policies_auto_absent_window CHECK (
        auto_absent_window_hours BETWEEN 1 AND 168
    );

-- ---------------------------------------------------------------------------
-- Leave policy: idempotency marker for the accrual job (D-58).
-- ---------------------------------------------------------------------------

ALTER TABLE polar_lev.lev_leave_policies
    ADD COLUMN last_accrual_run_at TIMESTAMPTZ;

-- ---------------------------------------------------------------------------
-- Runtime grants
-- ---------------------------------------------------------------------------

GRANT SELECT, INSERT, UPDATE ON polar_sys.sys_job_runs TO polar_runtime;

GRANT EXECUTE
    ON FUNCTION polar_sys.fn_sys_job_runs_transition_only()
    TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_sys
    GRANT SELECT, INSERT, UPDATE ON TABLES TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------
-- Tenant rows require the tenant context; platform rows are visible without
-- one. The application always inserts a tenant job run inside the tenant
-- transaction and a platform run with no tenant setting.

ALTER TABLE polar_sys.sys_job_runs ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_sys.sys_job_runs FORCE ROW LEVEL SECURITY;

CREATE POLICY sys_job_runs_tenant_policy ON polar_sys.sys_job_runs
    FOR ALL
    USING (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

CREATE POLICY sys_job_runs_platform_policy ON polar_sys.sys_job_runs
    FOR ALL
    USING (tenant_id IS NULL)
    WITH CHECK (tenant_id IS NULL);

-- ---------------------------------------------------------------------------
-- Scheduler manual-trigger permission
-- ---------------------------------------------------------------------------

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000274'::UUID,
         'SCHEDULER_JOB_RUN', 'Manually run a scheduled job for the tenant')
)
INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
SELECT np.permission_id, np.code, np.description,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM new_permissions np
WHERE NOT EXISTS (
    SELECT 1 FROM polar_iam.iam_permissions p
    WHERE p.code = np.code AND p.is_deleted = FALSE
);

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p ON p.code = 'SCHEDULER_JOB_RUN'
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
  AND p.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
