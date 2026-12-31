-- V55__phase12_backfill.sql
-- Phase 12 one-time data migration. Idempotent: safe to re-run on staging.
--
-- 1. emp_employees.qualification -> one emp_employee_education row.
-- 2. org_designations -> one org_positions row per designation.
-- 3. org_designations.job_grade_id from positions that already carry a grade.
--
-- The legacy schema stored no grade structure, so the third step can only copy a
-- grade that was assigned through the new position management screens; it never
-- invents a grade. All three steps are per tenant because FORCE RLS applies even
-- to the migration owner.

DO $$
DECLARE
    tenant_row RECORD;
BEGIN
    FOR tenant_row IN
        SELECT t.tenant_id
        FROM polar_tenant.tenant_tenants t
        WHERE t.is_deleted = FALSE
        ORDER BY t.tenant_id
    LOOP
        PERFORM set_config('app.tenant_id', tenant_row.tenant_id::text, true);

        -- 1. Education backfill.
        INSERT INTO polar_emp.emp_employee_education
            (tenant_id, employee_id, degree, is_highest,
             created_by, updated_by)
        SELECT e.tenant_id,
               e.employee_id,
               LEFT(TRIM(e.qualification), 200),
               TRUE,
               '00000000-0000-0000-0000-000000000000',
               '00000000-0000-0000-0000-000000000000'
        FROM polar_emp.emp_employees e
        WHERE e.is_deleted = FALSE
          AND e.qualification IS NOT NULL
          AND TRIM(e.qualification) <> ''
          AND NOT EXISTS (
              SELECT 1
              FROM polar_emp.emp_employee_education ed
              WHERE ed.tenant_id = e.tenant_id
                AND ed.employee_id = e.employee_id
                AND ed.is_deleted = FALSE
          );

        -- 2. Position backfill from designations.
        INSERT INTO polar_org.org_positions
            (tenant_id, position_code, position_title, designation_id,
             fte_budget, status, created_by, updated_by)
        SELECT d.tenant_id,
               d.designation_code,
               d.designation_name,
               d.designation_id,
               1.00,
               'OPEN',
               '00000000-0000-0000-0000-000000000000',
               '00000000-0000-0000-0000-000000000000'
        FROM polar_org.org_designations d
        WHERE d.is_deleted = FALSE
          AND NOT EXISTS (
              SELECT 1
              FROM polar_org.org_positions p
              WHERE p.tenant_id = d.tenant_id
                AND p.designation_id = d.designation_id
                AND p.is_deleted = FALSE
          )
        ON CONFLICT DO NOTHING;

        -- 3. Designation grade sync from an explicitly graded position.
        UPDATE polar_org.org_designations d
        SET job_grade_id = graded.job_grade_id,
            updated_at = CURRENT_TIMESTAMP,
            row_version = d.row_version + 1
        FROM (
            SELECT DISTINCT ON (p.designation_id)
                   p.tenant_id, p.designation_id, p.job_grade_id
            FROM polar_org.org_positions p
            WHERE p.tenant_id = tenant_row.tenant_id
              AND p.is_deleted = FALSE
              AND p.designation_id IS NOT NULL
              AND p.job_grade_id IS NOT NULL
            ORDER BY p.designation_id, p.created_at DESC
        ) graded
        WHERE d.tenant_id = graded.tenant_id
          AND d.designation_id = graded.designation_id
          AND d.job_grade_id IS NULL
          AND d.is_deleted = FALSE;
    END LOOP;

    PERFORM set_config('app.tenant_id', '', true);
END $$;

-- Rebuild the chart view once after the backfill. The refresh function is
-- SECURITY DEFINER and owned by the migration role.
SELECT polar_org.refresh_org_chart();
