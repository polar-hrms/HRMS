-- Polar branding: employee codes use the POL prefix by default.
ALTER TABLE polar_org.org_organization_profiles
    ALTER COLUMN employee_code_prefix SET DEFAULT 'POL';
