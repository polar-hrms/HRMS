-- V52__emp_profile_extensions.sql
-- Phase 12 employee profile extensions.
--
-- Passport and driving licence numbers are sensitive identifiers and follow the
-- same rule as PAN/Aadhaar: ciphertext only. No masked sibling columns are added
-- here because these are not exposed until Phase 12's statutory-id screens read
-- them through the encryption service.

ALTER TABLE polar_emp.emp_employees
    ADD COLUMN marital_status_id           UUID,
    ADD COLUMN blood_group                 VARCHAR(5),
    ADD COLUMN disability_status           VARCHAR(20),
    ADD COLUMN ex_serviceman                BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN passport_number_encrypted   BYTEA,
    ADD COLUMN passport_expiry             DATE,
    ADD COLUMN driving_license_encrypted   BYTEA,
    ADD COLUMN driving_license_expiry      DATE;

ALTER TABLE polar_emp.emp_employees
    ADD CONSTRAINT fk_emp_employees_marital_status
        FOREIGN KEY (marital_status_id)
        REFERENCES polar_sys.sys_marital_statuses (marital_status_id),
    ADD CONSTRAINT ck_emp_employees_blood_group
        CHECK (blood_group IS NULL OR blood_group IN ('A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-')),
    ADD CONSTRAINT ck_emp_employees_disability_status
        CHECK (disability_status IS NULL OR disability_status IN ('NONE', 'SPECIFIED', 'PREFER_NOT_TO_SAY'));
