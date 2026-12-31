-- V53__emp_nomination_details.sql
-- Phase 12 statutory nomination percentages (PF, gratuity, life insurance).
--
-- JSONB keeps the benefit set flexible. Shape:
--   {"pf": 50, "gratuity": 50, "lifeInsurance": 100}
-- Each share is 0-100. Validation of the sum per benefit lives in the service so
-- a single benefit can be added without a migration.

ALTER TABLE polar_emp.emp_employee_family
    ADD COLUMN nomination_details JSONB;

ALTER TABLE polar_emp.emp_employee_family
    ADD CONSTRAINT ck_emp_employee_family_nomination_object
        CHECK (nomination_details IS NULL OR jsonb_typeof(nomination_details) = 'object');
