-- V87__retire_unused_workflow_templates.sql
-- WF-LEAVE-007 / WF-ATT-007: Phase 11 seeded three workflow templates that no
-- engine reads (the leave engine uses STANDARD_SINGLE_STAGE and
-- MULTI_STAGE_MANAGER_HR from V70; regularization is single-stage). Soft-delete
-- the unused rows so admins only edit templates that take effect.

UPDATE polar_sys.sys_workflow_steps s
   SET is_deleted = TRUE, is_active = FALSE, status = 0,
       deleted_by = '00000000-0000-0000-0000-000000000000',
       deleted_at = CURRENT_TIMESTAMP,
       updated_by = '00000000-0000-0000-0000-000000000000',
       updated_at = CURRENT_TIMESTAMP,
       row_version = s.row_version + 1
  FROM polar_sys.sys_workflow_templates t
 WHERE s.template_id = t.template_id
   AND s.is_deleted = FALSE
   AND t.template_code IN (
       'LEAVE_APPROVAL_STANDARD',
       'LEAVE_APPROVAL_MULTI_STAGE',
       'ATTENDANCE_REGULARIZATION_STANDARD'
   )
   AND NOT EXISTS (
       SELECT 1 FROM polar_lev.lev_leave_approval_workflows w
        WHERE w.workflow_template_id = t.template_id
   );

UPDATE polar_sys.sys_workflow_templates t
   SET is_deleted = TRUE, is_active = FALSE, status = 0,
       deleted_by = '00000000-0000-0000-0000-000000000000',
       deleted_at = CURRENT_TIMESTAMP,
       updated_by = '00000000-0000-0000-0000-000000000000',
       updated_at = CURRENT_TIMESTAMP,
       row_version = t.row_version + 1
 WHERE t.template_code IN (
       'LEAVE_APPROVAL_STANDARD',
       'LEAVE_APPROVAL_MULTI_STAGE',
       'ATTENDANCE_REGULARIZATION_STANDARD'
   )
   AND t.is_deleted = FALSE
   AND NOT EXISTS (
       SELECT 1 FROM polar_lev.lev_leave_approval_workflows w
        WHERE w.workflow_template_id = t.template_id
   );
