-- V92__employee_probation_state.sql
-- WF-EMP-004: store the probation end date and the confirmation date on the
-- employee record instead of deriving them from lifecycle events only.

ALTER TABLE polar_emp.emp_employees
    ADD COLUMN probation_end_date DATE,
    ADD COLUMN confirmation_date DATE;

-- Backfill confirmation_date from existing append-only CONFIRMATION events.
UPDATE polar_emp.emp_employees e
SET confirmation_date = sub.max_date
FROM (
    SELECT tenant_id, employee_id, MAX(effective_date) AS max_date
    FROM polar_emp.emp_employee_lifecycle_events
    WHERE event_type = 'CONFIRMATION'
    GROUP BY tenant_id, employee_id
) sub
WHERE e.tenant_id = sub.tenant_id
  AND e.employee_id = sub.employee_id
  AND e.confirmation_date IS NULL;
