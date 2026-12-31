-- V71__update_platform_admin_credentials.sql
-- Replaces the V4 placeholder platform administrator (platform.admin@polar.local,
-- password_hash 'CHANGE_ME_AT_RUNTIME') with the production super administrator.
-- Only a BCrypt (cost 12) hash is stored here; the plaintext password is never
-- written to the repository. The row is matched by its seed primary key, so the
-- update applies even if the env-var bootstrap already replaced the placeholder hash.
-- Login grants PLATFORM_ADMIN to every active sys_platform_users row, and status is ACTIVE.

UPDATE polar_sys.sys_platform_users
SET email         = 'polar@gmail.com',
    password_hash = '$2a$12$eVQQqaOO9LFIiwCp7w5EyuoVISegQCE58kKKOGjx3FiIRtZakxHRa',
    display_name  = 'Polar Super Admin',
    status        = 1,
    is_active     = TRUE,
    is_deleted    = FALSE,
    updated_at    = CURRENT_TIMESTAMP,
    row_version   = row_version + 1
WHERE platform_user_id = '00000000-0000-0000-0000-000000000301';
