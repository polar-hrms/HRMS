-- V113__retire_unadvertised_plan_features.sql
-- GAP-M2-03 / owner decision 7: stop advertising unimplemented plan features
-- (API_ACCESS, API_CALLS_PER_MONTH, ADVANCED_REPORTS). The feature rows are
-- deactivated for history; plan mappings are removed so no plan or tenant
-- subscription response advertises them.

UPDATE polar_sys.sys_features
SET is_active = FALSE,
    status = 0,
    updated_at = CURRENT_TIMESTAMP
WHERE feature_code IN ('API_ACCESS', 'API_CALLS_PER_MONTH', 'ADVANCED_REPORTS');

DELETE FROM polar_sys.sys_plan_features
WHERE feature_id IN (
    SELECT feature_id FROM polar_sys.sys_features
    WHERE feature_code IN ('API_ACCESS', 'API_CALLS_PER_MONTH', 'ADVANCED_REPORTS')
);
