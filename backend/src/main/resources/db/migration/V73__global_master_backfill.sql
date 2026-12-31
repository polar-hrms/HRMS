-- V73__global_master_backfill.sql
-- Phase 14: populate the new global-master links and seed existing tenants.
--
-- Tenant tables are protected by FORCE RLS, so every statement runs inside a
-- per-tenant loop with app.tenant_id set transaction-locally. All statements are
-- idempotent: rerunning the migration never creates a duplicate link, row or
-- policy.

DO $$
DECLARE
    t RECORD;
BEGIN
    FOR t IN
        SELECT tenant_id
        FROM polar_tenant.tenant_tenants
        WHERE is_deleted = FALSE
        ORDER BY tenant_id
    LOOP
        PERFORM set_config('app.tenant_id', t.tenant_id::text, true);

        -- -------------------------------------------------------------------
        -- Provenance backfill (Pattern A)
        -- A tenant may hold two rows that map to the same platform record.
        -- Link only the oldest unlinked row, and never link a row when another
        -- row already claims that platform id (the partial unique index).
        -- -------------------------------------------------------------------
        WITH candidate AS (
            SELECT e.employment_type_id,
                   s.employment_type_id AS sys_id,
                   row_number() OVER (
                       PARTITION BY e.tenant_id, s.employment_type_id
                       ORDER BY e.created_at, e.employment_type_id
                   ) AS rn
            FROM polar_org.org_employment_types e
            JOIN polar_sys.sys_employment_types s
              ON upper(e.employment_type_code) = s.code
             AND s.is_deleted = FALSE
            WHERE e.tenant_id = t.tenant_id
              AND e.sys_employment_type_id IS NULL
              AND NOT EXISTS (
                  SELECT 1
                  FROM polar_org.org_employment_types linked
                  WHERE linked.tenant_id = e.tenant_id
                    AND linked.sys_employment_type_id = s.employment_type_id
                    AND linked.is_deleted = FALSE
              )
        )
        UPDATE polar_org.org_employment_types e
        SET sys_employment_type_id = c.sys_id
        FROM candidate c
        WHERE e.employment_type_id = c.employment_type_id
          AND c.rn = 1;

        WITH candidate AS (
            SELECT lt.leave_type_id,
                   c.leave_category_id AS sys_id,
                   row_number() OVER (
                       PARTITION BY lt.tenant_id, c.leave_category_id
                       ORDER BY lt.created_at, lt.leave_type_id
                   ) AS rn
            FROM polar_lev.lev_leave_types lt
            JOIN polar_sys.sys_leave_categories c
              ON (upper(lt.leave_type_code) = c.code
                  OR upper(lt.leave_type_name) = upper(c.name))
             AND c.is_deleted = FALSE
            WHERE lt.tenant_id = t.tenant_id
              AND lt.sys_leave_category_id IS NULL
              AND NOT EXISTS (
                  SELECT 1
                  FROM polar_lev.lev_leave_types linked
                  WHERE linked.tenant_id = lt.tenant_id
                    AND linked.sys_leave_category_id = c.leave_category_id
                    AND linked.is_deleted = FALSE
              )
        )
        UPDATE polar_lev.lev_leave_types lt
        SET sys_leave_category_id = c.sys_id
        FROM candidate c
        WHERE lt.leave_type_id = c.leave_type_id
          AND c.rn = 1;

        -- -------------------------------------------------------------------
        -- Gender backfill (Pattern B)
        -- -------------------------------------------------------------------
        UPDATE polar_emp.emp_employees e
        SET gender_id = g.gender_id
        FROM polar_sys.sys_genders g
        WHERE e.tenant_id = t.tenant_id
          AND upper(e.gender) = g.code
          AND e.gender_id IS NULL
          AND g.is_deleted = FALSE;

        -- -------------------------------------------------------------------
        -- Punch-type backfill (Pattern B)
        -- -------------------------------------------------------------------
        UPDATE polar_att.att_records r
        SET check_in_punch_type_id = p.punch_type_id
        FROM polar_sys.sys_punch_types p
        WHERE r.tenant_id = t.tenant_id
          AND r.check_in_source = p.code
          AND r.check_in_punch_type_id IS NULL
          AND p.is_deleted = FALSE;

        UPDATE polar_att.att_records r
        SET check_out_punch_type_id = p.punch_type_id
        FROM polar_sys.sys_punch_types p
        WHERE r.tenant_id = t.tenant_id
          AND r.check_out_source = p.code
          AND r.check_out_punch_type_id IS NULL
          AND p.is_deleted = FALSE;

        -- -------------------------------------------------------------------
        -- Document-category backfill (Pattern B)
        -- Normalize free text (ID Proof / id-proof / ID_PROOF) and leave
        -- unmatched rows NULL for manual review.
        -- -------------------------------------------------------------------
        UPDATE polar_emp.emp_employee_documents d
        SET document_category_id = c.document_category_id
        FROM polar_sys.sys_document_categories c
        WHERE d.tenant_id = t.tenant_id
          AND d.document_category_id IS NULL
          AND (
                upper(trim(both '_' from
                    regexp_replace(d.document_type, '[^a-zA-Z0-9]+', '_', 'g'))) = c.code
                OR upper(trim(d.document_type)) = upper(c.name)
              )
          AND c.is_deleted = FALSE;

        -- -------------------------------------------------------------------
        -- Profile geography backfill (Pattern B)
        -- Exact matches only; never guess a fuzzy state or city.
        -- -------------------------------------------------------------------
        UPDATE polar_org.org_organization_profiles p
        SET country_id = c.country_id
        FROM polar_sys.sys_countries c
        WHERE p.tenant_id = t.tenant_id
          AND upper(p.country) = c.iso_code
          AND p.country_id IS NULL
          AND c.is_deleted = FALSE;

        UPDATE polar_org.org_organization_profiles p
        SET state_id = s.state_id
        FROM polar_sys.sys_states s
        WHERE p.tenant_id = t.tenant_id
          AND p.country_id = s.country_id
          AND upper(trim(p.state)) = upper(s.name)
          AND p.state_id IS NULL
          AND s.is_deleted = FALSE;

        UPDATE polar_org.org_organization_profiles p
        SET city_id = ci.city_id
        FROM polar_sys.sys_cities ci
        WHERE p.tenant_id = t.tenant_id
          AND p.state_id = ci.state_id
          AND upper(trim(p.city)) = upper(ci.name)
          AND p.city_id IS NULL
          AND ci.is_deleted = FALSE;

        -- -------------------------------------------------------------------
        -- Conservative empty-tenant seeding
        -- Any row, including a soft-deleted one, means the tenant has made a
        -- configuration decision. Only a truly empty master table is seeded.
        -- -------------------------------------------------------------------
        IF NOT EXISTS (
            SELECT 1 FROM polar_org.org_employment_types
            WHERE tenant_id = t.tenant_id
        ) THEN
            INSERT INTO polar_org.org_employment_types
                (tenant_id, employment_type_code, employment_type_name,
                 description, sys_employment_type_id, created_by, updated_by)
            SELECT t.tenant_id, s.code, s.name, s.description,
                   s.employment_type_id,
                   '00000000-0000-0000-0000-000000000000',
                   '00000000-0000-0000-0000-000000000000'
            FROM polar_sys.sys_employment_types s
            WHERE s.is_active = TRUE AND s.is_deleted = FALSE
            ON CONFLICT DO NOTHING;
        END IF;

        IF NOT EXISTS (
            SELECT 1 FROM polar_lev.lev_leave_types
            WHERE tenant_id = t.tenant_id
        ) THEN
            INSERT INTO polar_lev.lev_leave_types
                (tenant_id, leave_type_code, leave_type_name, is_paid,
                 description, sys_leave_category_id, created_by, updated_by)
            SELECT t.tenant_id, c.code, c.name, c.is_paid, c.description,
                   c.leave_category_id,
                   '00000000-0000-0000-0000-000000000000',
                   '00000000-0000-0000-0000-000000000000'
            FROM polar_sys.sys_leave_categories c
            WHERE c.is_active = TRUE AND c.is_deleted = FALSE
            ON CONFLICT DO NOTHING;

            -- Policies only for the categories that carry a starter
            -- entitlement, and only for the types this run created.
            INSERT INTO polar_lev.lev_leave_policies
                (tenant_id, leave_type_id, leave_category_id,
                 annual_entitlement_days, accrual_frequency, effective_from,
                 created_by, updated_by)
            SELECT t.tenant_id, lt.leave_type_id, c.leave_category_id,
                   c.default_entitlement_days, 'NONE', CURRENT_DATE,
                   '00000000-0000-0000-0000-000000000000',
                   '00000000-0000-0000-0000-000000000000'
            FROM polar_lev.lev_leave_types lt
            JOIN polar_sys.sys_leave_categories c
              ON c.leave_category_id = lt.sys_leave_category_id
            WHERE lt.tenant_id = t.tenant_id
              AND lt.is_deleted = FALSE
              AND c.seed_default_policy = TRUE
              AND c.is_deleted = FALSE
              AND NOT EXISTS (
                  SELECT 1 FROM polar_lev.lev_leave_policies p
                  WHERE p.tenant_id = lt.tenant_id
                    AND p.leave_type_id = lt.leave_type_id
                    AND p.is_deleted = FALSE
                    AND p.is_active = TRUE
              )
            ON CONFLICT DO NOTHING;
        END IF;
    END LOOP;

    PERFORM set_config('app.tenant_id', '', true);
END $$;
