-- V49__org_probation_config.sql
-- Phase 12 probation configuration per tenant employment type.
--
-- The confirmation-review scheduler (Phase 13 onward) reads these values; the
-- Phase 12 API exposes them through the employment type resource.

ALTER TABLE polar_org.org_employment_types
    ADD COLUMN probation_period_months        SMALLINT NOT NULL DEFAULT 0,
    ADD COLUMN confirmation_review_before_days SMALLINT NOT NULL DEFAULT 0,
    ADD COLUMN auto_confirm_enabled           BOOLEAN  NOT NULL DEFAULT FALSE;

ALTER TABLE polar_org.org_employment_types
    ADD CONSTRAINT ck_org_employment_types_probation
        CHECK (probation_period_months BETWEEN 0 AND 24),
    ADD CONSTRAINT ck_org_employment_types_review_before
        CHECK (confirmation_review_before_days BETWEEN 0 AND 180),
    -- Auto-confirmation only makes sense when a probation period exists.
    ADD CONSTRAINT ck_org_employment_types_auto_confirm
        CHECK (auto_confirm_enabled = FALSE OR probation_period_months > 0);
