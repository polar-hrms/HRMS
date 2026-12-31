-- V95__soft_delete_unused_notification_channels.sql
-- WF-NOTIF-005: SMS and PUSH have no provider integration. Soft-delete the
-- disabled seed rows so the channel catalog does not imply support.

UPDATE polar_sys.sys_notification_channels
SET is_enabled = FALSE,
    status = 0,
    is_active = FALSE,
    is_deleted = TRUE,
    updated_by = created_by,
    updated_at = CURRENT_TIMESTAMP,
    deleted_by = created_by,
    deleted_at = CURRENT_TIMESTAMP,
    remarks = 'No provider integration; removed from the active channel catalog',
    row_version = row_version + 1
WHERE channel IN ('SMS', 'PUSH')
  AND is_deleted = FALSE;
