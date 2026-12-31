-- V89__scheduler_job_run_concurrency_guard.sql
-- WF-SCHED-002: at most one RUNNING row per tenant and job. Manual triggers and
-- the scheduled dispatcher both check this before inserting; the partial unique
-- index also closes the race between two requests.

CREATE UNIQUE INDEX uq_sys_job_runs_tenant_job_running
    ON polar_sys.sys_job_runs (tenant_id, job_name)
    WHERE status = 'RUNNING' AND tenant_id IS NOT NULL;
