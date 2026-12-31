-- V134__platform_ip_allowlist_settings.sql
-- PADM-005: optional platform console IP allowlist, off by default.

INSERT INTO polar_sys.sys_app_settings
    (setting_key, setting_value, description, created_by, updated_by)
VALUES
    ('security.ip_allowlist_enabled', 'false'::JSONB, 'Restrict platform console access by IP allowlist (default off)', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('security.ip_allowlist', '""'::JSONB, 'Comma-separated IP or CIDR entries allowed for the platform console', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT (setting_key) WHERE is_deleted = FALSE DO NOTHING;
