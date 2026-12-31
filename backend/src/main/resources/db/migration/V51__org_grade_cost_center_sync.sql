-- V51__org_grade_cost_center_sync.sql
-- Phase 12 cross-links: a designation carries its job grade, a department
-- carries its cost center. Both are nullable so existing rows stay valid until
-- an administrator assigns them.

ALTER TABLE polar_org.org_designations
    ADD COLUMN job_grade_id UUID;

ALTER TABLE polar_org.org_designations
    ADD CONSTRAINT fk_org_designations_job_grade
        FOREIGN KEY (tenant_id, job_grade_id)
        REFERENCES polar_org.org_job_grades (tenant_id, job_grade_id);

CREATE INDEX ix_org_designations_tenant_grade
    ON polar_org.org_designations (tenant_id, job_grade_id);

ALTER TABLE polar_org.org_departments
    ADD COLUMN cost_center_id UUID;

ALTER TABLE polar_org.org_departments
    ADD CONSTRAINT fk_org_departments_cost_center
        FOREIGN KEY (tenant_id, cost_center_id)
        REFERENCES polar_org.org_cost_centers (tenant_id, cost_center_id);

CREATE INDEX ix_org_departments_tenant_cost_center
    ON polar_org.org_departments (tenant_id, cost_center_id);
