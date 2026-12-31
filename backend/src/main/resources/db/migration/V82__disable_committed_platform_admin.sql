-- V82__disable_committed_platform_admin.sql
-- PA-01: V71 wrote a real platform administrator email and BCrypt hash into the
-- seed row. This migration removes that committed credential and restores the
-- non-credential placeholder. The real credential is provisioned on startup
-- from APP_PLATFORM_ADMIN_EMAIL and APP_PLATFORM_ADMIN_PASSWORD
-- (PlatformAdminPasswordBootstrap).

UPDATE polar_sys.sys_platform_users
SET email         = 'platform.admin@polar.local',
    password_hash = 'CHANGE_ME_AT_RUNTIME',
    display_name  = 'Platform Administrator',
    status        = 1,
    is_active     = TRUE,
    is_deleted    = FALSE,
    updated_at    = CURRENT_TIMESTAMP,
    row_version   = row_version + 1
WHERE platform_user_id = '00000000-0000-0000-0000-000000000301';
