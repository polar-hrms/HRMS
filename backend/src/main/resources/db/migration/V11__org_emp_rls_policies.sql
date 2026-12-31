-- V11__org_emp_rls_policies.sql
-- Row-Level Security for the Phase 4 organization and core HR tables.
--
-- All nine tables are tenant-owned. The runtime role is NOBYPASSRLS, and FORCE
-- applies the policy even to the table owner so accidental owner-role queries
-- cannot read across tenants.
--
-- The policy is identical to the Phase 2 and Phase 3 tenant policies:
--   tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
-- With no tenant setting the right-hand side is NULL and no rows match.

ALTER TABLE polar_org.org_organization_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_organization_profiles FORCE ROW LEVEL SECURITY;
CREATE POLICY org_organization_profiles_tenant_policy ON polar_org.org_organization_profiles
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_departments ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_departments FORCE ROW LEVEL SECURITY;
CREATE POLICY org_departments_tenant_policy ON polar_org.org_departments
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_designations ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_designations FORCE ROW LEVEL SECURITY;
CREATE POLICY org_designations_tenant_policy ON polar_org.org_designations
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_branches ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_branches FORCE ROW LEVEL SECURITY;
CREATE POLICY org_branches_tenant_policy ON polar_org.org_branches
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_work_locations ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_work_locations FORCE ROW LEVEL SECURITY;
CREATE POLICY org_work_locations_tenant_policy ON polar_org.org_work_locations
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_org.org_employment_types ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_org.org_employment_types FORCE ROW LEVEL SECURITY;
CREATE POLICY org_employment_types_tenant_policy ON polar_org.org_employment_types
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_emp.emp_employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employees FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employees_tenant_policy ON polar_emp.emp_employees
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_emp.emp_employee_addresses ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_addresses FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_addresses_tenant_policy ON polar_emp.emp_employee_addresses
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_emp.emp_employee_contacts ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_contacts FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_contacts_tenant_policy ON polar_emp.emp_employee_contacts
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_emp.emp_employee_documents ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_emp.emp_employee_documents FORCE ROW LEVEL SECURITY;
CREATE POLICY emp_employee_documents_tenant_policy ON polar_emp.emp_employee_documents
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
