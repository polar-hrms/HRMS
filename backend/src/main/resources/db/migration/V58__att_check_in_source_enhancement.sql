-- V58__att_check_in_source_enhancement.sql
-- Phase 13 punch source tracking and device metadata.
--
-- Existing rows used the two-value SELF/HR vocabulary. They are translated to
-- the Phase 11 punch-type vocabulary before the old check constraints are
-- replaced, so the migration is backward compatible.

ALTER TABLE polar_att.att_records
    DROP CONSTRAINT ck_att_records_check_in_source;
ALTER TABLE polar_att.att_records
    DROP CONSTRAINT ck_att_records_check_out_source;

UPDATE polar_att.att_records
SET check_in_source = 'SELF_WEB'
WHERE check_in_source = 'SELF';

UPDATE polar_att.att_records
SET check_out_source = 'SELF_WEB'
WHERE check_out_source = 'SELF';

UPDATE polar_att.att_records
SET check_in_source = 'HR_MANUAL'
WHERE check_in_source = 'HR';

UPDATE polar_att.att_records
SET check_out_source = 'HR_MANUAL'
WHERE check_out_source = 'HR';

ALTER TABLE polar_att.att_records
    ALTER COLUMN check_in_source TYPE VARCHAR(20),
    ALTER COLUMN check_out_source TYPE VARCHAR(20);

ALTER TABLE polar_att.att_records
    ADD COLUMN device_id  VARCHAR(120),
    ADD COLUMN ip_address VARCHAR(45),
    ADD COLUMN geo_lat    NUMERIC(9,6),
    ADD COLUMN geo_lng    NUMERIC(9,6);

ALTER TABLE polar_att.att_records
    ADD CONSTRAINT ck_att_records_check_in_source CHECK (
        (check_in_at IS NULL AND check_in_source IS NULL)
        OR
        (check_in_at IS NOT NULL AND check_in_source IN (
            'SELF_MOBILE', 'SELF_WEB', 'KIOSK', 'BIOMETRIC', 'API', 'HR_MANUAL'
        ))
    );

ALTER TABLE polar_att.att_records
    ADD CONSTRAINT ck_att_records_check_out_source CHECK (
        (check_out_at IS NULL AND check_out_source IS NULL)
        OR
        (check_out_at IS NOT NULL AND check_out_source IN (
            'SELF_MOBILE', 'SELF_WEB', 'KIOSK', 'BIOMETRIC', 'API', 'HR_MANUAL'
        ))
    );

ALTER TABLE polar_att.att_records
    ADD CONSTRAINT ck_att_records_geo_pair CHECK (
        (geo_lat IS NULL AND geo_lng IS NULL)
        OR (geo_lat IS NOT NULL AND geo_lng IS NOT NULL)
    );

ALTER TABLE polar_att.att_records
    ADD CONSTRAINT ck_att_records_geo_range CHECK (
        (geo_lat IS NULL OR geo_lat BETWEEN -90 AND 90)
        AND (geo_lng IS NULL OR geo_lng BETWEEN -180 AND 180)
    );
