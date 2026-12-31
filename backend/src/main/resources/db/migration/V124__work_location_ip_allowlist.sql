-- V124__work_location_ip_allowlist.sql
-- GAP-M5-01: optional per-work-location IP allow-list for self check-in/out.

ALTER TABLE polar_org.org_work_locations
    ADD COLUMN ip_allowlist VARCHAR(1000);

COMMENT ON COLUMN polar_org.org_work_locations.ip_allowlist IS
    'Optional comma-separated IP addresses or CIDR ranges allowed to self punch; NULL allows all networks.';
