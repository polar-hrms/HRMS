-- Tenant/HR administrators may override any open stage. The history row keeps
-- the explicit OVERRIDE action so the bypass is auditable.
ALTER TABLE polar_lev.lev_leave_approvals
    DROP CONSTRAINT ck_lev_leave_approvals_action;

ALTER TABLE polar_lev.lev_leave_approvals
    ADD CONSTRAINT ck_lev_leave_approvals_action CHECK (
        action IN ('APPROVED', 'REJECTED', 'CANCELLED', 'OVERRIDE')
    );
