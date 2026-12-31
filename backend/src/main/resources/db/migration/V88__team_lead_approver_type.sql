-- V88__team_lead_approver_type.sql
-- WF-ORG-002 / WF-LEAVE-003: add the TEAM_LEAD leave approver type. Team lead
-- resolution reuses org_teams / org_team_members through TeamLeadLookup.

ALTER TABLE polar_lev.lev_leave_approval_stages
    DROP CONSTRAINT ck_lev_leave_approval_stages_approver;

ALTER TABLE polar_lev.lev_leave_approval_stages
    ADD CONSTRAINT ck_lev_leave_approval_stages_approver CHECK (
        approver_type IN ('MANAGER', 'SKIP_LEVEL', 'HR', 'DESIGNATION', 'USER_GROUP', 'TEAM_LEAD')
    );
