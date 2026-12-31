-- V84__demo_tenant_hyderabad_branch.sql
-- Replace the seeded Pune branch/work-location data on the existing demo tenant
-- with Hyderabad equivalents. Applied migrations (including the V31 geography
-- master, which legitimately contains Pune/Maharashtra) are not modified.
-- Updates are scoped to the polar-demo tenant and skip renames when the
-- target code already exists, so startup never fails on a unique conflict.

DO $$
DECLARE
    demo_tenant_id UUID;
    country_in_id UUID;
    state_telangana_id UUID;
    city_hyderabad_id UUID;
BEGIN
    SELECT t.tenant_id
      INTO demo_tenant_id
      FROM polar_tenant.tenant_tenants t
     WHERE t.slug = 'polar-demo'
       AND t.is_deleted = FALSE
     LIMIT 1;

    IF demo_tenant_id IS NULL THEN
        RETURN;
    END IF;

    SELECT c.country_id
      INTO country_in_id
      FROM polar_sys.sys_countries c
     WHERE c.iso_code = 'IN'
       AND c.is_deleted = FALSE
     LIMIT 1;

    SELECT s.state_id
      INTO state_telangana_id
      FROM polar_sys.sys_states s
     WHERE s.country_id = country_in_id
       AND s.name = 'Telangana'
       AND s.is_deleted = FALSE
     LIMIT 1;

    SELECT ci.city_id
      INTO city_hyderabad_id
      FROM polar_sys.sys_cities ci
     WHERE ci.state_id = state_telangana_id
       AND ci.name = 'Hyderabad'
       AND ci.is_deleted = FALSE
     LIMIT 1;

    PERFORM set_config('app.tenant_id', demo_tenant_id::text, true);

    UPDATE polar_org.org_branches
       SET branch_code = 'HYD-HQ',
           branch_name = 'Hyderabad HQ',
           address_line1 = 'Hyderabad HQ Campus',
           city = 'Hyderabad',
           state = 'Telangana',
           pin_code = '500001',
           country_id = CASE WHEN country_in_id IS NOT NULL
                             THEN country_in_id ELSE country_id END,
           state_id = CASE WHEN state_telangana_id IS NOT NULL
                           THEN state_telangana_id ELSE state_id END,
           city_id = CASE WHEN city_hyderabad_id IS NOT NULL
                          THEN city_hyderabad_id ELSE city_id END,
           updated_by = '00000000-0000-0000-0000-000000000000',
           updated_at = CURRENT_TIMESTAMP,
           row_version = row_version + 1
     WHERE tenant_id = demo_tenant_id
       AND branch_code = 'PUNE-HQ'
       AND is_deleted = FALSE
       AND NOT EXISTS (
           SELECT 1
             FROM polar_org.org_branches existing
            WHERE existing.tenant_id = demo_tenant_id
              AND existing.branch_code = 'HYD-HQ'
              AND existing.is_deleted = FALSE
       );

    UPDATE polar_org.org_work_locations
       SET work_location_code = 'HYD-F1',
           work_location_name = 'Hyderabad Office Floor 1',
           address_line1 = 'Hyderabad HQ Campus, Floor 1',
           city = 'Hyderabad',
           state = 'Telangana',
           pin_code = '500001',
           country_id = CASE WHEN country_in_id IS NOT NULL
                             THEN country_in_id ELSE country_id END,
           state_id = CASE WHEN state_telangana_id IS NOT NULL
                           THEN state_telangana_id ELSE state_id END,
           city_id = CASE WHEN city_hyderabad_id IS NOT NULL
                          THEN city_hyderabad_id ELSE city_id END,
           updated_by = '00000000-0000-0000-0000-000000000000',
           updated_at = CURRENT_TIMESTAMP,
           row_version = row_version + 1
     WHERE tenant_id = demo_tenant_id
       AND work_location_code = 'PUNE-F1'
       AND is_deleted = FALSE
       AND NOT EXISTS (
           SELECT 1
             FROM polar_org.org_work_locations existing
            WHERE existing.tenant_id = demo_tenant_id
              AND existing.work_location_code = 'HYD-F1'
              AND existing.is_deleted = FALSE
       );

    UPDATE polar_att.att_holidays
       SET description = 'Hyderabad location holiday',
           updated_by = '00000000-0000-0000-0000-000000000000',
           updated_at = CURRENT_TIMESTAMP,
           row_version = row_version + 1
     WHERE tenant_id = demo_tenant_id
       AND description = 'Pune location holiday'
       AND is_deleted = FALSE;

    PERFORM set_config('app.tenant_id', '', true);
END $$;
