-- V63__create_shift_swap_requests.sql
-- Phase 13 shift swap requests.
--
-- Employees request a one-day swap with a colleague. Approval exchanges the
-- two employees' resolved shifts for that date by creating single-day shift
-- assignments; historical assignments are preserved.

CREATE TABLE polar_shift.shift_swap_requests (
    swap_request_id           UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                 UUID        NOT NULL,
    requester_id              UUID        NOT NULL,
    target_employee_id        UUID        NOT NULL,
    requester_assignment_id   UUID        NOT NULL,
    target_assignment_id      UUID        NOT NULL,
    swap_date                 DATE        NOT NULL,
    reason                    TEXT        NOT NULL,
    request_status            VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    requested_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by               UUID,
    reviewed_at               TIMESTAMPTZ,
    review_remarks            TEXT,
    status                    SMALLINT    NOT NULL DEFAULT 1,
    is_active                 BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted                BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by                UUID        NOT NULL,
    created_at                TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                UUID        NOT NULL,
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                UUID,
    deleted_at                TIMESTAMPTZ,
    row_version               BIGINT      NOT NULL DEFAULT 1,
    remarks                   TEXT,
    CONSTRAINT pk_shift_swap_requests PRIMARY KEY (swap_request_id),
    CONSTRAINT ck_shift_swap_requests_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_shift_swap_requests_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_shift_swap_requests_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_shift_swap_requests_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_shift_swap_requests_different_employee CHECK (
        requester_id <> target_employee_id
    ),
    CONSTRAINT ck_shift_swap_requests_request_status CHECK (
        request_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')
    ),
    CONSTRAINT ck_shift_swap_requests_review CHECK (
        (request_status = 'PENDING'
            AND reviewed_by IS NULL AND reviewed_at IS NULL)
        OR
        (request_status IN ('APPROVED', 'REJECTED')
            AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
        OR
        (request_status = 'CANCELLED')
    ),
    CONSTRAINT fk_shift_swap_requests_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_shift_swap_requests_requester
        FOREIGN KEY (tenant_id, requester_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_shift_swap_requests_target
        FOREIGN KEY (tenant_id, target_employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_shift_swap_requests_requester_assignment
        FOREIGN KEY (tenant_id, requester_assignment_id)
        REFERENCES polar_shift.shift_assignments (tenant_id, shift_assignment_id),
    CONSTRAINT fk_shift_swap_requests_target_assignment
        FOREIGN KEY (tenant_id, target_assignment_id)
        REFERENCES polar_shift.shift_assignments (tenant_id, shift_assignment_id)
);

CREATE UNIQUE INDEX uq_shift_swap_requests_pending_pair
    ON polar_shift.shift_swap_requests
        (tenant_id, requester_id, target_employee_id, swap_date)
    WHERE is_deleted = FALSE AND request_status = 'PENDING';

CREATE INDEX ix_shift_swap_requests_tenant_status
    ON polar_shift.shift_swap_requests (tenant_id, request_status, requested_at DESC)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_shift_swap_requests_tenant_requester
    ON polar_shift.shift_swap_requests (tenant_id, requester_id, swap_date DESC)
    WHERE is_deleted = FALSE;

-- Swap guard rails live on the tenant attendance policy.
ALTER TABLE polar_att.att_policies
    ADD COLUMN swap_max_per_month INT NOT NULL DEFAULT 4,
    ADD COLUMN swap_min_notice_hours INT NOT NULL DEFAULT 24;

ALTER TABLE polar_att.att_policies
    ADD CONSTRAINT ck_att_policies_swap_max CHECK (swap_max_per_month BETWEEN 0 AND 31),
    ADD CONSTRAINT ck_att_policies_swap_notice CHECK (
        swap_min_notice_hours BETWEEN 0 AND 720
    );

ALTER TABLE polar_shift.shift_swap_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_shift.shift_swap_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY shift_swap_requests_tenant_policy
    ON polar_shift.shift_swap_requests
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_shift.shift_swap_requests TO polar_runtime;
