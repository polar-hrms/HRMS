-- V50__org_chart_materialized_view.sql
-- Phase 12 read-optimised organization chart.
--
-- PostgreSQL does not support row-level security on materialized views. The view
-- therefore carries tenant_id and every application query filters on it
-- explicitly (OrgChartRepository). SELECT is the only privilege granted; the
-- runtime role refreshes it through the SECURITY DEFINER function below, whose
-- owner is the migration role.

CREATE MATERIALIZED VIEW polar_org.org_org_chart_mv AS
WITH RECURSIVE chart AS (
    SELECT
        e.tenant_id,
        e.employee_id,
        e.employee_code,
        TRIM(CONCAT_WS(' ', e.first_name, e.middle_name, e.last_name)) AS full_name,
        dg.designation_name,
        dp.department_name,
        e.reporting_manager_id,
        e.employment_status,
        1 AS level,
        e.employee_id::text AS path
    FROM polar_emp.emp_employees e
    LEFT JOIN polar_org.org_designations dg
        ON dg.tenant_id = e.tenant_id AND dg.designation_id = e.designation_id
    LEFT JOIN polar_org.org_departments dp
        ON dp.tenant_id = e.tenant_id AND dp.department_id = e.department_id
    WHERE e.is_deleted = FALSE
      AND e.reporting_manager_id IS NULL

    UNION ALL

    SELECT
        e.tenant_id,
        e.employee_id,
        e.employee_code,
        TRIM(CONCAT_WS(' ', e.first_name, e.middle_name, e.last_name)),
        dg.designation_name,
        dp.department_name,
        e.reporting_manager_id,
        e.employment_status,
        c.level + 1,
        c.path || '/' || e.employee_id::text
    FROM polar_emp.emp_employees e
    JOIN chart c
        ON c.tenant_id = e.tenant_id AND c.employee_id = e.reporting_manager_id
    LEFT JOIN polar_org.org_designations dg
        ON dg.tenant_id = e.tenant_id AND dg.designation_id = e.designation_id
    LEFT JOIN polar_org.org_departments dp
        ON dp.tenant_id = e.tenant_id AND dp.department_id = e.department_id
    WHERE e.is_deleted = FALSE
      AND c.level < 50
)
SELECT
    c.tenant_id,
    c.employee_id,
    c.employee_code,
    c.full_name,
    c.designation_name,
    c.department_name,
    c.reporting_manager_id,
    c.employment_status,
    c.level,
    c.path,
    (
        SELECT COUNT(*)
        FROM polar_emp.emp_employees child
        WHERE child.tenant_id = c.tenant_id
          AND child.reporting_manager_id = c.employee_id
          AND child.is_deleted = FALSE
    ) AS child_count
FROM chart c;

-- Unique index: required by the chart lookup and enables CONCURRENTLY refreshes
-- if a future deployment needs them.
CREATE UNIQUE INDEX uq_org_org_chart_mv_tenant_employee
    ON polar_org.org_org_chart_mv (tenant_id, employee_id);

CREATE INDEX ix_org_org_chart_mv_tenant_manager
    ON polar_org.org_org_chart_mv (tenant_id, reporting_manager_id);

GRANT SELECT ON polar_org.org_org_chart_mv TO polar_runtime;

CREATE OR REPLACE FUNCTION polar_org.refresh_org_chart()
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = polar_org, pg_temp
AS $$
BEGIN
    -- Plain REFRESH (not CONCURRENTLY) so the call is valid inside the
    -- application's transaction and immediately visible to it.
    REFRESH MATERIALIZED VIEW polar_org.org_org_chart_mv;
END;
$$;

REVOKE ALL ON FUNCTION polar_org.refresh_org_chart() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION polar_org.refresh_org_chart() TO polar_runtime;
