-- V76__branch_geography_links.sql
-- Phase 15: platform geography ids on branches and work locations.
--
-- Existing text address fields stay for one more release cycle. New writes can
-- carry the ids; the service validates the parent chain. The backfill matches
-- exact platform names (and ISO country codes) only, so no row is assigned a
-- guessed geography.

ALTER TABLE polar_org.org_branches
    ADD COLUMN country_id UUID,
    ADD COLUMN state_id   UUID,
    ADD COLUMN city_id    UUID;

ALTER TABLE polar_org.org_branches
    ADD CONSTRAINT fk_org_branches_country
        FOREIGN KEY (country_id) REFERENCES polar_sys.sys_countries (country_id),
    ADD CONSTRAINT fk_org_branches_state
        FOREIGN KEY (state_id) REFERENCES polar_sys.sys_states (state_id),
    ADD CONSTRAINT fk_org_branches_city
        FOREIGN KEY (city_id) REFERENCES polar_sys.sys_cities (city_id);

CREATE INDEX ix_org_branches_tenant_country
    ON polar_org.org_branches (tenant_id, country_id);
CREATE INDEX ix_org_branches_tenant_state
    ON polar_org.org_branches (tenant_id, state_id);
CREATE INDEX ix_org_branches_tenant_city
    ON polar_org.org_branches (tenant_id, city_id);

ALTER TABLE polar_org.org_work_locations
    ADD COLUMN country_id UUID,
    ADD COLUMN state_id   UUID,
    ADD COLUMN city_id    UUID;

ALTER TABLE polar_org.org_work_locations
    ADD CONSTRAINT fk_org_work_locations_country
        FOREIGN KEY (country_id) REFERENCES polar_sys.sys_countries (country_id),
    ADD CONSTRAINT fk_org_work_locations_state
        FOREIGN KEY (state_id) REFERENCES polar_sys.sys_states (state_id),
    ADD CONSTRAINT fk_org_work_locations_city
        FOREIGN KEY (city_id) REFERENCES polar_sys.sys_cities (city_id);

CREATE INDEX ix_org_work_locations_tenant_country
    ON polar_org.org_work_locations (tenant_id, country_id);
CREATE INDEX ix_org_work_locations_tenant_state
    ON polar_org.org_work_locations (tenant_id, state_id);
CREATE INDEX ix_org_work_locations_tenant_city
    ON polar_org.org_work_locations (tenant_id, city_id);

-- Exact backfill. The tenant setting is switched per tenant because FORCE RLS
-- applies to the migration owner as well.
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

        UPDATE polar_org.org_branches b
        SET country_id = c.country_id
        FROM polar_sys.sys_countries c
        WHERE b.tenant_id = tenant_row.tenant_id
          AND b.country_id IS NULL
          AND upper(b.country) = upper(c.iso_code)
          AND c.is_deleted = FALSE;

        UPDATE polar_org.org_branches b
        SET state_id = s.state_id
        FROM polar_sys.sys_states s
        WHERE b.tenant_id = tenant_row.tenant_id
          AND b.state_id IS NULL
          AND b.country_id = s.country_id
          AND upper(trim(b.state)) = upper(trim(s.name))
          AND s.is_deleted = FALSE;

        UPDATE polar_org.org_branches b
        SET city_id = ci.city_id
        FROM polar_sys.sys_cities ci
        WHERE b.tenant_id = tenant_row.tenant_id
          AND b.city_id IS NULL
          AND b.state_id = ci.state_id
          AND upper(trim(b.city)) = upper(trim(ci.name))
          AND ci.is_deleted = FALSE;

        UPDATE polar_org.org_work_locations w
        SET country_id = b.country_id
        FROM polar_org.org_branches b
        WHERE w.tenant_id = tenant_row.tenant_id
          AND w.branch_id = b.branch_id
          AND w.country_id IS NULL;

        UPDATE polar_org.org_work_locations w
        SET state_id = s.state_id
        FROM polar_sys.sys_states s
        WHERE w.tenant_id = tenant_row.tenant_id
          AND w.state_id IS NULL
          AND w.country_id = s.country_id
          AND upper(trim(w.state)) = upper(trim(s.name))
          AND s.is_deleted = FALSE;

        UPDATE polar_org.org_work_locations w
        SET city_id = ci.city_id
        FROM polar_sys.sys_cities ci
        WHERE w.tenant_id = tenant_row.tenant_id
          AND w.city_id IS NULL
          AND w.state_id = ci.state_id
          AND upper(trim(w.city)) = upper(trim(ci.name))
          AND ci.is_deleted = FALSE;
    END LOOP;

    PERFORM set_config('app.tenant_id', '', true);
END $$;
