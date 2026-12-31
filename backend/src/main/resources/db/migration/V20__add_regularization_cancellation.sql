-- V20__add_regularization_cancellation.sql
-- Phase 6 recheck: employees may withdraw their own pending regularization
-- requests. CANCELLED is a terminal request state that is not a review outcome:
-- it carries no reviewer, no attendance link, and writes no attendance history.
--
-- V18 intentionally used a column check instead of a PostgreSQL enum, so the
-- new state only requires replacing the three request-state constraints.

ALTER TABLE polar_att.att_regularization_requests
    DROP CONSTRAINT ck_att_regularization_requests_request_status,
    DROP CONSTRAINT ck_att_regularization_requests_review_state,
    DROP CONSTRAINT ck_att_regularization_requests_reviewed;

ALTER TABLE polar_att.att_regularization_requests
    ADD CONSTRAINT ck_att_regularization_requests_request_status CHECK (
        request_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')
    ),
    ADD CONSTRAINT ck_att_regularization_requests_review_state CHECK (
        (
            request_status IN ('PENDING', 'REJECTED', 'CANCELLED')
            AND attendance_id IS NULL
        )
        OR
        (
            request_status = 'APPROVED'
            AND attendance_id IS NOT NULL
        )
    ),
    ADD CONSTRAINT ck_att_regularization_requests_reviewed CHECK (
        (
            request_status IN ('PENDING', 'CANCELLED')
            AND reviewed_by IS NULL
            AND reviewed_at IS NULL
        )
        OR
        (
            request_status IN ('APPROVED', 'REJECTED')
            AND reviewed_by IS NOT NULL
            AND reviewed_at IS NOT NULL
        )
    );
